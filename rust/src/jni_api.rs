use crate::accounts::Account;
use crate::http::Client;
use crate::installer::{self, InstalledInfo, Paths};
use crate::launch;
use crate::manifest::VersionManifest;
use crate::runtime::{self, RuntimeManifest};
use crate::settings::Settings;
use jni::objects::{GlobalRef, JObject, JString, JValue};
use jni::sys::{jboolean, jstring, JNI_FALSE};
use jni::{JNIEnv, JavaVM};
use std::sync::{Mutex, OnceLock};
use std::time::{Duration, Instant};

static PATHS: OnceLock<Paths> = OnceLock::new();
static CLIENT: OnceLock<Client> = OnceLock::new();

struct Sink {
    vm: JavaVM,
    target: GlobalRef,
    last: Mutex<Instant>,
}

impl Sink {
    fn new(env: &mut JNIEnv, target: &JObject) -> anyhow::Result<Self> {
        Ok(Self {
            vm: env.get_java_vm()?,
            target: env.new_global_ref(target)?,
            last: Mutex::new(Instant::now() - Duration::from_secs(5)),
        })
    }

    fn report(&self, stage: &str, done: u64, total: u64) {
        let final_update = total > 0 && done >= total;
        {
            let mut last = match self.last.lock() {
                Ok(guard) => guard,
                Err(_) => return,
            };
            if !final_update && last.elapsed() < Duration::from_millis(120) {
                return;
            }
            *last = Instant::now();
        }
        let call = |env: &mut JNIEnv| {
            let Ok(stage) = env.new_string(stage) else { return };
            let stage = JObject::from(stage);
            let values = [JValue::Object(&stage), JValue::Long(done as i64), JValue::Long(total as i64)];
            let _ = env.call_method(&self.target, "onProgress", "(Ljava/lang/String;JJ)V", &values);
            let _ = env.exception_clear();
        };
        match self.vm.get_env() {
            Ok(mut env) => call(&mut env),
            Err(_) => {
                if let Ok(mut env) = self.vm.attach_current_thread_permanently() {
                    call(&mut env);
                }
            }
        }
    }
}

fn get_string(env: &mut JNIEnv, value: &JString) -> anyhow::Result<String> {
    Ok(env.get_string(value)?.into())
}

fn paths() -> anyhow::Result<&'static Paths> {
    PATHS.get().ok_or_else(|| anyhow::anyhow!("core is not initialised"))
}

fn client() -> &'static Client {
    CLIENT.get_or_init(Client::new)
}

fn json<T: serde::Serialize>(value: &T) -> anyhow::Result<String> {
    Ok(serde_json::to_string(value)?)
}

fn finish(env: &mut JNIEnv, result: anyhow::Result<String>) -> jstring {
    match result {
        Ok(text) => match env.new_string(text) {
            Ok(value) => value.into_raw(),
            Err(err) => {
                let _ = env.throw_new("java/lang/RuntimeException", err.to_string());
                std::ptr::null_mut()
            }
        },
        Err(err) => {
            let _ = env.throw_new("java/lang/IllegalStateException", format!("{:#}", err));
            std::ptr::null_mut()
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_reverfyx_wave_core_WaveCore_nativeInit(
    mut env: JNIEnv,
    _this: JObject,
    root: JString,
) -> jstring {
    let result = (|| {
        let root = get_string(&mut env, &root)?;
        let paths = Paths::new(root);
        paths.ensure()?;
        let _ = PATHS.set(paths);
        json(&serde_json::json!({ "ok": true, "version": crate::VERSION }))
    })();
    finish(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_reverfyx_wave_core_WaveCore_nativeSetMirror(
    mut env: JNIEnv,
    _this: JObject,
    source: JString,
    base: JString,
) -> jstring {
    let result = (|| {
        let src = get_string(&mut env, &source)?;
        let raw = get_string(&mut env, &base)?;
        let base = if raw.trim().is_empty() { None } else { Some(raw.as_str()) };
        crate::http::set_mirror(&src, base);
        Ok("ok".to_string())
    })();
    finish(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_reverfyx_wave_core_WaveCore_nativeManifest(
    mut env: JNIEnv,
    _this: JObject,
    force: jboolean,
) -> jstring {
    let result = (|| {
        let paths = paths()?;
        let manifest = VersionManifest::load(client(), &paths.manifest_cache(), force != JNI_FALSE)?;
        json(&manifest)
    })();
    finish(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_reverfyx_wave_core_WaveCore_nativeInstalled(mut env: JNIEnv, _this: JObject) -> jstring {
    let result = (|| {
        let paths = paths()?;
        json(&installer::installed(paths)?)
    })();
    finish(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_reverfyx_wave_core_WaveCore_nativeInstall(
    mut env: JNIEnv,
    _this: JObject,
    version: JString,
    callback: JObject,
) -> jstring {
    let result = (|| {
        let paths = paths()?;
        let id = get_string(&mut env, &version)?;
        let sink = Sink::new(&mut env, &callback)?;
        let info: InstalledInfo = installer::install(paths, client(), &id, false, &mut |stage, done, total| {
            sink.report(stage, done, total);
        })?;
        json(&info)
    })();
    finish(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_reverfyx_wave_core_WaveCore_nativeUninstall(
    mut env: JNIEnv,
    _this: JObject,
    version: JString,
) -> jstring {
    let result = (|| {
        let paths = paths()?;
        let id = get_string(&mut env, &version)?;
        installer::uninstall(paths, &id)?;
        Ok("ok".to_string())
    })();
    finish(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_reverfyx_wave_core_WaveCore_nativeInstallRuntime(
    mut env: JNIEnv,
    _this: JObject,
    manifest_json: JString,
    java_major: jni::sys::jint,
    renderer: JString,
    callback: JObject,
) -> jstring {
    let result = (|| {
        let paths = paths()?;
        let raw = get_string(&mut env, &manifest_json)?;
        let renderer = get_string(&mut env, &renderer)?;
        let manifest = RuntimeManifest::from_json(&raw)?;
        let sink = Sink::new(&mut env, &callback)?;
        let info = runtime::ensure(paths, client(), &manifest, java_major as u32, &renderer, &mut |stage, done, total| {
            sink.report(stage, done, total);
        })?;
        json(&info)
    })();
    finish(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_reverfyx_wave_core_WaveCore_nativeLaunch(
    mut env: JNIEnv,
    _this: JObject,
    version: JString,
    account_json: JString,
    settings_json: JString,
    runtime_json: JString,
) -> jstring {
    let result = (|| {
        let paths = paths()?;
        let id = get_string(&mut env, &version)?;
        let account = Account::from_json(&get_string(&mut env, &account_json)?)?;
        let settings = Settings::from_json(&get_string(&mut env, &settings_json)?)?;
        let manifest = RuntimeManifest::from_json(&get_string(&mut env, &runtime_json)?)?;
        let result = launch::launch(paths, &id, &account, &settings, &manifest)?;
        json(&result)
    })();
    finish(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_reverfyx_wave_core_WaveCore_nativeLaunchArgv(
    mut env: JNIEnv,
    _this: JObject,
    version: JString,
    account_json: JString,
    settings_json: JString,
    runtime_json: JString,
) -> jstring {
    let result = (|| {
        let paths = paths()?;
        let id = get_string(&mut env, &version)?;
        let account = Account::from_json(&get_string(&mut env, &account_json)?)?;
        let settings = Settings::from_json(&get_string(&mut env, &settings_json)?)?;
        let manifest = RuntimeManifest::from_json(&get_string(&mut env, &runtime_json)?)?;
        let plan = launch::launch_argv(paths, &id, &account, &settings, &manifest)?;
        json(&plan)
    })();
    finish(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_reverfyx_wave_core_WaveCore_nativeUploadLog(
    mut env: JNIEnv,
    _this: JObject,
    log_path: JString,
) -> jstring {
    let result = (|| {
        let log = get_string(&mut env, &log_path)?;
        let mut payload = format!("wave {} stage\n", crate::VERSION);
        if let Ok(bytes) = std::fs::read(&log) {
            let start = bytes.len().saturating_sub(600_000);
            let start = (start..bytes.len()).find(|i| bytes[*i] & 0xC0 != 0x80).unwrap_or(bytes.len());
            payload.push_str(&String::from_utf8_lossy(&bytes[start..]));
        }
        Ok::<_, anyhow::Error>(match crate::http::Client::new().upload_log_result(&payload) {
            Ok(url) => url,
            Err(err) => format!("ERR: {:#}", err),
        })
    })();
    finish(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_reverfyx_wave_core_WaveCore_nativeGameExited(
    mut env: JNIEnv,
    _this: JObject,
    log_path: JString,
    code: jni::sys::jint,
) -> jstring {
    let result = (|| {
        let log = get_string(&mut env, &log_path)?;
        let path = std::path::PathBuf::from(&log);
        let mut payload = format!("wave {} exit={}\n", crate::VERSION, code);
        if let Ok(bytes) = std::fs::read(&path) {
            let start = bytes.len().saturating_sub(600_000);
            let start = (start..bytes.len()).find(|i| bytes[*i] & 0xC0 != 0x80).unwrap_or(bytes.len());
            payload.push_str(&String::from_utf8_lossy(&bytes[start..]));
        }
        let url = crate::http::Client::new().upload_log(&payload);
        if let Some(parent) = path.parent() {
            let body = match &url {
                Some(u) => format!("{}\n{}", code, u),
                None => code.to_string(),
            };
            let _ = std::fs::write(parent.join(".last_exit"), body);
        }
        Ok::<_, anyhow::Error>(url.unwrap_or_default())
    })();
    finish(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_reverfyx_wave_core_WaveCore_nativeDefaultSettings(
    mut env: JNIEnv,
    _this: JObject,
    ram_mb: jni::sys::jint,
) -> jstring {
    let result = (|| {
        let mut settings = Settings::default();
        let ram = ram_mb.max(0) as u32;
        if ram > 0 {
            settings.ram_mb = (ram / 3).clamp(1024, 4096);
        }
        settings.min_ram_mb = 512;
        json(&settings)
    })();
    finish(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_reverfyx_wave_core_WaveCore_nativeOfflineAccount(
    mut env: JNIEnv,
    _this: JObject,
    name: JString,
) -> jstring {
    let result = (|| {
        let name = get_string(&mut env, &name)?;
        let account = Account::offline(&name)?;
        json(&account)
    })();
    finish(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_reverfyx_wave_core_WaveCore_nativeFabricInstall(
    mut env: JNIEnv,
    _this: JObject,
    game: JString,
) -> jstring {
    let result = (|| {
        let paths = paths()?;
        let game = get_string(&mut env, &game)?;
        let value = crate::addons::fabric_install(paths, client(), &game, None)?;
        json(&value)
    })();
    finish(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_reverfyx_wave_core_WaveCore_nativeModSearch(
    mut env: JNIEnv,
    _this: JObject,
    query: JString,
    kind: JString,
    source: JString,
    api_key: JString,
    loader: JString,
    game: JString,
    offset: jni::sys::jint,
    limit: jni::sys::jint,
) -> jstring {
    let result = (|| {
        let query = get_string(&mut env, &query)?;
        let kind = get_string(&mut env, &kind)?;
        let source = get_string(&mut env, &source)?;
        let api_key = get_string(&mut env, &api_key)?;
        let loader = get_string(&mut env, &loader)?;
        let game = get_string(&mut env, &game)?;
        let value = crate::addons::search(client(), &query, &kind, &source, &api_key, &loader, &game, offset.max(0) as u32, limit.max(1) as u32)?;
        json(&value)
    })();
    finish(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_reverfyx_wave_core_WaveCore_nativeModInstall(
    mut env: JNIEnv,
    _this: JObject,
    project: JString,
    kind: JString,
    source: JString,
    api_key: JString,
    game_dir: JString,
    game: JString,
    loader: JString,
) -> jstring {
    let result = (|| {
        let project = get_string(&mut env, &project)?;
        let kind = get_string(&mut env, &kind)?;
        let source = get_string(&mut env, &source)?;
        let api_key = get_string(&mut env, &api_key)?;
        let dir = get_string(&mut env, &game_dir)?;
        let game = get_string(&mut env, &game)?;
        let loader = get_string(&mut env, &loader)?;
        let value = crate::addons::install_project(client(), std::path::Path::new(&dir), &project, &kind, &source, &api_key, &game, &loader)?;
        json(&value)
    })();
    finish(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_reverfyx_wave_core_WaveCore_nativeZipInstall(
    mut env: JNIEnv,
    _this: JObject,
    url: JString,
    kind: JString,
    game_dir: JString,
    name: JString,
) -> jstring {
    let result = (|| {
        let url = get_string(&mut env, &url)?;
        let kind = get_string(&mut env, &kind)?;
        let dir = get_string(&mut env, &game_dir)?;
        let name = get_string(&mut env, &name)?;
        let named = if name.trim().is_empty() { None } else { Some(name.as_str()) };
        let value = crate::addons::install_zip(client(), std::path::Path::new(&dir), &url, &kind, named)?;
        json(&value)
    })();
    finish(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_reverfyx_wave_core_WaveCore_nativeModList(
    mut env: JNIEnv,
    _this: JObject,
    kind: JString,
    game_dir: JString,
) -> jstring {
    let result = (|| {
        let kind = get_string(&mut env, &kind)?;
        let dir = get_string(&mut env, &game_dir)?;
        let files = crate::addons::list(std::path::Path::new(&dir), &kind)?;
        json(&files)
    })();
    finish(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_reverfyx_wave_core_WaveCore_nativeAddonDelete(
    mut env: JNIEnv,
    _this: JObject,
    path: JString,
) -> jstring {
    let result = (|| {
        let path = get_string(&mut env, &path)?;
        crate::addons::delete(std::path::Path::new(&path))?;
        Ok("ok".to_string())
    })();
    finish(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_reverfyx_wave_core_WaveCore_nativeHttpGet(
    mut env: JNIEnv,
    _this: JObject,
    url: JString,
) -> jstring {
    let result = (|| {
        let url = get_string(&mut env, &url)?;
        client().get_string(&url)
    })();
    finish(&mut env, result)
}
