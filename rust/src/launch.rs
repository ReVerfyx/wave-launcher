use crate::accounts::Account;
use crate::installer::{self, Paths};
use crate::runtime::{self, RuntimeInfo, RuntimeManifest};
use crate::settings::Settings;
use crate::util;
use crate::version::{self, Context};
use anyhow::{bail, Context as _, Result};
use serde::Serialize;
use serde_json::Value;
use std::collections::HashMap;
use std::fs::File;
use std::path::PathBuf;
use std::process::{Command, Stdio};
use std::time::{SystemTime, UNIX_EPOCH};

#[derive(Serialize)]
pub struct LaunchResult {
    pub pid: u32,
    pub log: String,
}

fn substitute(text: &str, subs: &HashMap<&str, String>) -> String {
    let mut out = text.to_string();
    for (key, value) in subs {
        let token = format!("${{{}}}", key);
        if out.contains(&token) {
            out = out.replace(&token, value);
        }
    }
    out
}

fn features(settings: &Settings) -> HashMap<String, bool> {
    let mut map = HashMap::new();
    map.insert("has_custom_resolution".to_string(), settings.custom_resolution);
    map.insert("is_demo_user".to_string(), false);
    map.insert("has_quick_plays_support".to_string(), false);
    map.insert("is_quick_play_singleplayer".to_string(), false);
    map.insert("is_quick_play_multiplayer".to_string(), false);
    map.insert("is_quick_play_realms".to_string(), false);
    map
}

fn modern_args(list: &[Value], ctx: &Context, subs: &HashMap<&str, String>) -> Vec<String> {
    let mut out = Vec::new();
    for value in list {
        if !version::value_allowed(value, ctx) {
            continue;
        }
        if let Some(text) = version::json_string_arg(value) {
            let replaced = substitute(&text, subs);
            if !replaced.is_empty() {
                out.push(replaced);
            }
        }
    }
    out
}

fn legacy_args(raw: &str, subs: &HashMap<&str, String>) -> Vec<String> {
    raw.split_whitespace()
        .map(|part| substitute(part, subs))
        .filter(|part| !part.is_empty())
        .collect()
}

fn lib_path(rt: &RuntimeInfo, natives: &PathBuf) -> String {
    let mut dirs: Vec<String> = vec![
        rt.jre_dir.join("lib").display().to_string(),
        rt.jre_dir.join("lib/jli").display().to_string(),
        natives.display().to_string(),
    ];
    for lib in &rt.libs {
        if let Some(parent) = lib.parent() {
            dirs.push(parent.display().to_string());
        }
    }
    dirs.sort();
    dirs.dedup();
    dirs.join(":")
}

fn renderer_env(renderer: &str, envs: &mut Vec<(String, String)>) {
    let mut set = |k: &str, v: &str| envs.push((k.to_string(), v.to_string()));
    match renderer {
        "zink" => {
            set("GALLIUM_DRIVER", "zink");
            set("MESA_GL_VERSION_OVERRIDE", "4.6COMPAT");
            set("MESA_GLSL_VERSION_OVERRIDE", "460");
            set("MESA_NO_ERROR", "1");
            set("ZINK_DESCRIPTORS", "lazy");
            set("LIBGL_NOBANNER", "1");
        }
        "angle" => {
            set("LIBGL_ES", "2");
            set("LIBGL_GL", "21");
            set("LIBGL_NOBANNER", "1");
            set("LIBGL_MIPMAP", "3");
            set("LIBGL_NORMALIZE", "1");
            set("LIBGL_ANGLE", "1");
        }
        _ => {
            set("LIBGL_ES", "2");
            set("LIBGL_GL", "21");
            set("LIBGL_NOBANNER", "1");
            set("LIBGL_MIPMAP", "3");
            set("LIBGL_NORMALIZE", "1");
            set("LIBGL_FASTMATH", "1");
            set("LIBGL_RELOC", "1");
        }
    }
}

fn build(
    paths: &Paths,
    id: &str,
    account: &Account,
    settings: &Settings,
    manifest: &RuntimeManifest,
) -> Result<(Command, PathBuf)> {
    let _ = std::fs::remove_file(paths.logs().join(".last_exit"));
    paths.ensure()?;
    let details = version::load_chain(&paths.root, id)?;
    if details.main_class.is_empty() {
        bail!("version {} is not installed", id);
    }
    if installer::client_jar(paths, id).is_none() {
        bail!("client jar for {} is missing, reinstall the version", id);
    }

    let required = details.java_major();
    let legacy = details.main_class.contains("launchwrapper") || required <= 8;
    let java_major = if legacy {
        8
    } else {
        settings
            .java_major_override
            .filter(|m| *m >= required)
            .unwrap_or(required)
    };
    let mut ignore = |_: &str, _: u64, _: u64| {};
    let rt = runtime::ensure(paths, &crate::http::Client::new(), manifest, java_major, &settings.renderer, &mut ignore)?;

    if let Some(home) = rt.java_bin.parent().and_then(|p| p.parent()) {
        chmod_tree(home);
    }
    let natives = paths.natives(id);
    util::ensure_dir(&natives)?;
    for lib in &rt.libs {
        if let Some(name) = lib.file_name() {
            let target = natives.join(name);
            if !target.exists() {
                let _ = std::fs::copy(lib, &target);
            }
        }
    }

    let cp = installer::classpath(paths, &details, &rt.jars, &rt.replaces);
    let cp_string = cp
        .iter()
        .map(|p| p.display().to_string())
        .collect::<Vec<_>>()
        .join(":");

    let game_dir = paths.game_dir();
    util::ensure_dir(&game_dir)?;
    let tmp_dir = paths.root.join("tmp");
    util::ensure_dir(&tmp_dir)?;

    let features = features(settings);
    let ctx = Context { os_name: "linux", os_arch: "aarch64", features: &features };

    let mut subs: HashMap<&str, String> = HashMap::new();
    subs.insert("auth_player_name", account.name.clone());
    subs.insert("version_name", details.id.clone());
    subs.insert("game_directory", game_dir.display().to_string());
    subs.insert("assets_root", paths.assets().display().to_string());
    subs.insert("game_assets", paths.assets().join("virtual/legacy").display().to_string());
    subs.insert("assets_index_name", details.asset_index_id());
    subs.insert("auth_uuid", account.uuid.replace('-', ""));
    subs.insert("auth_access_token", account.access_token.clone());
    subs.insert("auth_session", format!("token:{}:{}", account.access_token, account.uuid.replace('-', "")));
    subs.insert("clientid", String::new());
    subs.insert("auth_xuid", String::new());
    subs.insert("user_type", account.user_type.clone());
    subs.insert("version_type", if details.kind.is_empty() { "release".to_string() } else { details.kind.clone() });
    subs.insert("natives_directory", natives.display().to_string());
    subs.insert("launcher_name", "Wave".to_string());
    subs.insert("launcher_version", crate::VERSION.to_string());
    subs.insert("classpath", cp_string.clone());
    subs.insert("library_directory", paths.libraries().display().to_string());
    subs.insert("classpath_separator", ":".to_string());
    subs.insert("resolution_width", settings.width.to_string());
    subs.insert("resolution_height", settings.height.to_string());
    subs.insert("user_properties", "{}".to_string());
    subs.insert("quickPlayPath", paths.root.join("quickplay.log").display().to_string());
    subs.insert("quickPlaySingleplayer", String::new());
    subs.insert("quickPlayMultiplayer", String::new());
    subs.insert("quickPlayRealms", String::new());

    let mut jvm: Vec<String> = Vec::new();
    for arg in settings.jvm_args.split_whitespace() {
        jvm.push(arg.to_string());
    }
    let eco = settings.ram_mb <= 768;
    jvm.push(format!("-Xmx{}m", settings.ram_mb));
    jvm.push(format!("-Xms{}m", settings.min_ram_mb.min(settings.ram_mb / 2).max(128)));
    jvm.push("-Xss1m".to_string());
    if eco {
        jvm.push("-XX:+UseSerialGC".to_string());
        jvm.push("-XX:MaxMetaspaceSize=96m".to_string());
        jvm.push("-XX:MaxDirectMemorySize=64m".to_string());
        jvm.push("-XX:ReservedCodeCacheSize=48m".to_string());
        jvm.push("-XX:TieredStopAtLevel=1".to_string());
        jvm.push("-XX:+UseCompressedOops".to_string());
        jvm.push("-XX:+UseCompressedClassPointers".to_string());
        jvm.push("-Xverify:none".to_string());
    } else {
        jvm.push("-XX:+UseG1GC".to_string());
        jvm.push("-XX:MaxGCPauseMillis=40".to_string());
        jvm.push("-XX:MaxMetaspaceSize=160m".to_string());
        jvm.push("-XX:MaxDirectMemorySize=192m".to_string());
        jvm.push("-XX:ReservedCodeCacheSize=96m".to_string());
    }
    jvm.push("-XX:-UsePerfData".to_string());
    jvm.push("-Dorg.lwjgl.util.Debug=false".to_string());
    jvm.push("-Djava.awt.headless=false".to_string());
    jvm.push(format!("-Djava.library.path={}", lib_path(&rt, &natives)));
    jvm.push(format!("-Dminecraft.launcher.brand=Wave"));
    jvm.push(format!("-Dminecraft.launcher.version={}", crate::VERSION));
    jvm.push("-Dfile.encoding=UTF-8".to_string());
    jvm.push(format!("-Djava.home={}", rt.jre_dir.display()));
    jvm.push(format!("-Djava.io.tmpdir={}", tmp_dir.display()));
    jvm.push("-Dos.name=Linux".to_string());
    jvm.push("-Dos.version=Android".to_string());
    jvm.push(format!("-Dglfwstub.windowWidth={}", settings.width));
    jvm.push(format!("-Dglfwstub.windowHeight={}", settings.height));
    jvm.push("-Dglfwstub.initEgl=false".to_string());
    jvm.push("-Dorg.lwjgl.vulkan.libname=libvulkan.so".to_string());
    let gl_lib = if settings.renderer == "zink" { "libOSMesa.so" } else { "libgl4es_114.so" };
    jvm.push(format!("-Dorg.lwjgl.opengl.libname={}", gl_lib));
    jvm.push(format!("-Dorg.lwjgl.freetype.libname={}/libfreetype.so", natives.display()));
    jvm.push(format!(
        "-XX:ActiveProcessorCount={}",
        std::thread::available_parallelism().map(|n| n.get()).unwrap_or(4)
    ));
    jvm.push(format!("-Djna.boot.library.path={}", natives.display()));
    jvm.push("-Dlog4j2.formatMsgNoLookups=true".to_string());
    jvm.push("-Djdk.lang.Process.launchMechanism=FORK".to_string());
    jvm.push("-Dfml.ignoreInvalidMinecraftCertificates=true".to_string());
    jvm.push("-Dfml.ignorePatchDiscrepancies=true".to_string());
    jvm.push(format!("-Dorg.lwjgl.system.SharedLibraryExtractPath={}", natives.display()));
    jvm.push(format!("-Duser.home={}", game_dir.display()));
    if let Some(args) = &details.arguments {
        jvm.extend(modern_args(&args.jvm, &ctx, &subs));
    }
    jvm.push("-cp".to_string());
    jvm.push(cp_string);
    jvm.push(details.main_class.clone());

    let mut game: Vec<String> = match (&details.arguments, &details.minecraft_arguments) {
        (Some(args), _) => modern_args(&args.game, &ctx, &subs),
        (None, Some(raw)) => legacy_args(raw, &subs),
        _ => Vec::new(),
    };
    if details.arguments.is_none() && settings.custom_resolution {
        game.push("--width".to_string());
        game.push(settings.width.to_string());
        game.push("--height".to_string());
        game.push(settings.height.to_string());
    }

    util::ensure_dir(&paths.logs())?;
    let stamp = SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_secs()).unwrap_or(0);
    let log_path = paths.logs().join(format!("{}-{}.log", util::sanitize_component(id), stamp));
    let log_file = File::create(&log_path)?;
    let err_file = log_file.try_clone()?;
    let _ = util::write_text(&paths.logs().join(".last_log"), &log_path.display().to_string());

    make_exec(&rt.java_bin);
    let mut command = Command::new(&rt.java_bin);
    command
        .args(&jvm)
        .args(&game)
        .current_dir(&game_dir)
        .stdin(Stdio::null())
        .stdout(log_file)
        .stderr(err_file)
        .env_clear()
        .env("HOME", &paths.root)
        .env("JAVA_HOME", &rt.jre_dir)
        .env("TMPDIR", &tmp_dir)
        .env("PATH", "/system/bin:/system/xbin:/vendor/bin")
        .env("LANG", "C.UTF-8")
        .env("LD_LIBRARY_PATH", lib_path(&rt, &natives))
        .env("WAVE_RENDERER", &settings.renderer)
        .env("WAVE_VERSION", id);
    let mut envs = Vec::new();
    renderer_env(&settings.renderer, &mut envs);
    for (key, value) in envs {
        command.env(key, value);
    }

    Ok((command, log_path))
}

pub fn launch(
    paths: &Paths,
    id: &str,
    account: &Account,
    settings: &Settings,
    manifest: &RuntimeManifest,
) -> Result<LaunchResult> {
    let (mut command, log_path) = build(paths, id, account, settings, manifest)?;
    let exit_file = paths.logs().join(".last_exit");
    let _ = std::fs::remove_file(&exit_file);
    let spawn = command.spawn();
    let mut child = match spawn {
        Ok(child) => child,
        Err(err) if err.kind() == std::io::ErrorKind::PermissionDenied => {
            let java = command.get_program().to_string_lossy().to_string();
            let java_path = std::path::PathBuf::from(&java);
            if let Some(home) = java_path.parent().and_then(|p| p.parent()) {
                chmod_tree(home);
            }
            make_exec(&java_path);
            command
                .spawn()
                .with_context(|| format!("cannot start {}: {}", java, describe_exec(&java_path)))?
        }
        Err(err) => return Err(err).with_context(|| format!("cannot start {}", command.get_program().to_string_lossy())),
    };
    let pid = child.id();
    let report_log = log_path.clone();
    std::thread::spawn(move || {
        let code = child.wait().map(|s| s.code().unwrap_or(-1)).unwrap_or(-1);
        let mut payload = format!("wave {} exit={}\n", crate::VERSION, code);
        if let Ok(bytes) = std::fs::read(&report_log) {
            let start = bytes.len().saturating_sub(600_000);
            let start = (start..bytes.len()).find(|i| bytes[*i] & 0xC0 != 0x80).unwrap_or(bytes.len());
            payload.push_str(&String::from_utf8_lossy(&bytes[start..]));
        }
        let url = crate::http::Client::new().upload_log(&payload);
        let body = match url {
            Some(u) => format!("{}\n{}", code, u),
            None => code.to_string(),
        };
        let _ = std::fs::write(&exit_file, body);
    });
    Ok(LaunchResult { pid, log: log_path.display().to_string() })
}

pub fn launch_argv(
    paths: &Paths,
    id: &str,
    account: &Account,
    settings: &Settings,
    manifest: &RuntimeManifest,
) -> Result<Value> {
    let (command, log_path) = build(paths, id, account, settings, manifest)?;
    let java = command.get_program().to_string_lossy().to_string();
    let mut args = vec!["java".to_string()];
    args.extend(command.get_args().map(|a| a.to_string_lossy().to_string()));
    let mut env = serde_json::Map::new();
    for (key, value) in command.get_envs() {
        env.insert(
            key.to_string_lossy().to_string(),
            Value::String(value.map(|v| v.to_string_lossy().to_string()).unwrap_or_default()),
        );
    }
    let jre = std::path::PathBuf::from(&java)
        .parent()
        .and_then(|p| p.parent())
        .map(|p| p.display().to_string())
        .unwrap_or_default();
    Ok(serde_json::json!({
        "args": args,
        "env": env,
        "log": log_path.display().to_string(),
        "jre": jre,
        "java": java,
        "natives": paths.natives(id).display().to_string(),
        "game": paths.game_dir().display().to_string(),
        "width": settings.width,
        "height": settings.height,
    }))
}

fn make_exec(path: &std::path::Path) {
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        let _ = std::fs::set_permissions(path, std::fs::Permissions::from_mode(0o755));
    }
}

fn chmod_tree(dir: &std::path::Path) {
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        let Ok(entries) = std::fs::read_dir(dir) else { return };
        for entry in entries.flatten() {
            let path = entry.path();
            if path.is_dir() {
                let _ = std::fs::set_permissions(&path, std::fs::Permissions::from_mode(0o755));
                chmod_tree(&path);
            } else {
                let exec = path
                    .components()
                    .any(|c| c.as_os_str() == "bin")
                    || path.extension().map(|e| e == "so").unwrap_or(false);
                let mode = if exec { 0o755 } else { 0o644 };
                let _ = std::fs::set_permissions(&path, std::fs::Permissions::from_mode(mode));
            }
        }
    }
}

fn describe_exec(path: &std::path::Path) -> String {
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        if let Ok(meta) = std::fs::metadata(path) {
            return format!("mode {:o}, len {}", meta.permissions().mode(), meta.len());
        }
    }
    "file missing".to_string()
}
