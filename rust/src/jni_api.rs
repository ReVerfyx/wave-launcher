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
