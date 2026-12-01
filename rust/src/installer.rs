use crate::http::{Client, Job};
use crate::manifest::VersionManifest;
use crate::util;
use crate::version::{self, Context, VersionDetails};
use anyhow::{bail, Context as _, Result};
use serde::{Deserialize, Serialize};
use std::collections::{HashMap, HashSet};
use std::path::{Path, PathBuf};
use std::time::{SystemTime, UNIX_EPOCH};

#[derive(Clone, Debug)]
pub struct Paths {
    pub root: PathBuf,
}

impl Paths {
    pub fn new(root: impl Into<PathBuf>) -> Self {
        Self { root: root.into() }
    }
    pub fn versions(&self) -> PathBuf {
        self.root.join("versions")
    }
    pub fn libraries(&self) -> PathBuf {
        self.root.join("libraries")
    }
    pub fn assets(&self) -> PathBuf {
        self.root.join("assets")
    }
    pub fn runtime(&self) -> PathBuf {
        self.root.join("runtime")
    }
    pub fn logs(&self) -> PathBuf {
        self.root.join("logs")
    }
    pub fn natives(&self, id: &str) -> PathBuf {
        self.versions().join(id).join("natives")
    }
    pub fn game_dir(&self) -> PathBuf {
        self.root.join("game")
    }
    pub fn manifest_cache(&self) -> PathBuf {
        self.root.join("version_manifest.json")
    }
    pub fn ensure(&self) -> Result<()> {
        for dir in [self.versions(), self.libraries(), self.assets(), self.runtime(), self.logs(), self.game_dir()] {
            util::ensure_dir(&dir)?;
        }
        Ok(())
    }
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct InstalledInfo {
    pub id: String,
    #[serde(rename = "type", default)]
    pub kind: String,
    pub installed_at: u64,
    pub java_major: u32,
    #[serde(default)]
    pub release_time: Option<String>,
}

#[derive(Deserialize)]
struct AssetIndex {
    #[serde(default)]
    objects: HashMap<String, AssetObject>,
}

#[derive(Deserialize, Clone)]
struct AssetObject {
    hash: String,
    #[serde(default)]
    size: u64,
}

fn features() -> HashMap<String, bool> {
    let mut map = HashMap::new();
    map.insert("has_custom_resolution".to_string(), false);
    map.insert("is_demo_user".to_string(), false);
    map.insert("has_quick_plays_support".to_string(), false);
    map.insert("is_quick_play_singleplayer".to_string(), false);
    map.insert("is_quick_play_multiplayer".to_string(), false);
    map.insert("is_quick_play_realms".to_string(), false);
    map
}

pub fn install(
    paths: &Paths,
    client: &Client,
    id: &str,
    _force: bool,
    progress: &mut dyn FnMut(&str, u64, u64),
) -> Result<InstalledInfo> {
    paths.ensure()?;
    let manifest = VersionManifest::load(client, &paths.manifest_cache(), false)?;
    let entry = match manifest.find(id) {
        Some(e) => e.clone(),
        None => bail!("unknown version: {}", id),
    };

    let version_dir = paths.versions().join(id);
    util::ensure_dir(&version_dir)?;
    let version_json = version_dir.join(format!("{}.json", id));
    client.download(&entry.url, &version_json, entry.sha1.as_deref(), None, &mut |d, t| {
        progress("version", d, t)
    })?;

    let details: VersionDetails = util::read_json(&version_json)?;
    if details.main_class.is_empty() {
        bail!("version {} has no main class", id);
    }

    if let Some(artifact) = details.client_artifact() {
        let dest = version_dir.join(format!("{}.jar", id));
        client.download(&artifact.url, &dest, artifact.sha1.as_deref(), artifact.size, &mut |d, t| {
            progress("client", d, t)
        })?;
    }

    let ctx = Context {
        os_name: "linux",
        os_arch: "aarch64",
        features: &features(),
    };
    let mut natives: Vec<String> = Vec::new();
    let libs: Vec<_> = details
        .libraries
        .iter()
        .filter(|lib| version::allowed(&lib.rules, &ctx))
        .collect();
    let mut jobs: Vec<Job> = Vec::new();
    for lib in libs {
        if let Some(classifier) = lib.native_classifier("linux") {
            natives.push(classifier);
        }
        if let Some(artifact) = lib.resolved_artifact() {
            let dest = paths.libraries().join(artifact.file_path(&lib.name));
            jobs.push(Job {
                url: artifact.url.clone(),
                dest,
                sha1: artifact.sha1.clone(),
                size: artifact.size,
            });
        }
    }
    if !jobs.is_empty() {
        progress("libraries", 0, jobs.len() as u64);
    }
    let total_jobs = jobs.len();
    client.parallel(jobs, 6, &mut |d, t| {
        let scaled = if t > 0 { (d as f64 / t as f64 * total_jobs as f64) as u64 } else { 0 };
        progress("libraries", scaled.min(total_jobs as u64), total_jobs as u64);
    })?;
    if !natives.is_empty() {
        util::write_json(&version_dir.join("natives.json"), &natives)?;
    }

    if let Some(index_ref) = &details.asset_index {
        if !index_ref.url.is_empty() {
            let index_path = paths.assets().join("indexes").join(format!("{}.json", index_ref.id));
            client.download(&index_ref.url, &index_path, index_ref.sha1.as_deref(), index_ref.size, &mut |d, t| {
                progress("assets-index", d, t)
            })?;
            install_assets(paths, client, &index_path, progress)?;
        }
    }

    let info = InstalledInfo {
        id: id.to_string(),
        kind: entry.kind,
        installed_at: SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_secs()).unwrap_or(0),
        java_major: details.java_major(),
        release_time: Some(entry.release_time),
    };
    util::write_json(&version_dir.join("installed.json"), &info)?;
    progress("done", 1, 1);
    Ok(info)
}

fn install_assets(
    paths: &Paths,
    client: &Client,
    index_path: &Path,
    progress: &mut dyn FnMut(&str, u64, u64),
) -> Result<()> {
    let index: AssetIndex = util::read_json(index_path).context("reading asset index")?;
    let total = index.objects.len() as u64;
    let mut jobs = Vec::with_capacity(index.objects.len());
    for object in index.objects.values() {
        if object.hash.len() < 2 {
            continue;
        }
        let dest = paths
            .assets()
            .join("objects")
            .join(&object.hash[0..2])
            .join(&object.hash);
        let size = if object.size > 0 { Some(object.size) } else { None };
        jobs.push(Job {
            url: format!("https://resources.download.minecraft.net/{}/{}", &object.hash[0..2], object.hash),
            dest,
            sha1: Some(object.hash.clone()),
            size,
        });
    }
    let assets_len = jobs.len() as u64;
    client.parallel(jobs, 10, &mut |d, t| {
        let scaled = if t > 0 { (d as f64 / t as f64 * assets_len as f64) as u64 } else { 0 };
        progress("assets", scaled.min(assets_len).max(0), total);
    })?;
    progress("assets", total, total);
    Ok(())
}

pub fn installed(paths: &Paths) -> Result<Vec<InstalledInfo>> {
    let mut result = Vec::new();
    let dir = paths.versions();
    if !dir.exists() {
        return Ok(result);
    }
    for entry in std::fs::read_dir(dir)? {
        let entry = entry?;
        let marker = entry.path().join("installed.json");
        if marker.exists() {
            if let Ok(info) = util::read_json::<InstalledInfo>(&marker) {
                result.push(info);
            }
        }
    }
    result.sort_by(|a, b| b.installed_at.cmp(&a.installed_at));
    Ok(result)
}

pub fn uninstall(paths: &Paths, id: &str) -> Result<()> {
    let dir = paths.versions().join(id);
    if dir.exists() {
        std::fs::remove_dir_all(dir)?;
    }
    Ok(())
}

pub fn client_jar(paths: &Paths, id: &str) -> Option<PathBuf> {
    let mut current = id.to_string();
    for _ in 0..4 {
        let candidate = paths.versions().join(&current).join(format!("{}.jar", current));
        if candidate.exists() {
            return Some(candidate);
        }
        let json_path = paths.versions().join(&current).join(format!("{}.json", current));
        let details: VersionDetails = match util::read_json(&json_path) {
            Ok(value) => value,
            Err(_) => return None,
        };
        match details.inherits_from {
            Some(parent) if !parent.is_empty() => current = parent,
            _ => return None,
        }
    }
    None
}

pub fn classpath(
    paths: &Paths,
    details: &VersionDetails,
    runtime_jars: &[PathBuf],
    replaces: &[String],
) -> Vec<PathBuf> {
    let ctx = Context {
        os_name: "linux",
        os_arch: "aarch64",
        features: &features(),
    };
    let mut seen: HashSet<PathBuf> = HashSet::new();
    let mut result: Vec<PathBuf> = Vec::new();
    let push = |path: PathBuf, seen: &mut HashSet<PathBuf>, result: &mut Vec<PathBuf>| {
        if seen.insert(path.clone()) {
            result.push(path);
        }
    };
    for jar in runtime_jars {
        push(jar.clone(), &mut seen, &mut result);
    }
    for lib in &details.libraries {
        if !version::allowed(&lib.rules, &ctx) {
            continue;
        }
        if replaces.iter().any(|prefix| lib.name.starts_with(prefix.as_str())) {
            continue;
        }
        if let Some(artifact) = lib.resolved_artifact() {
            push(paths.libraries().join(artifact.file_path(&lib.name)), &mut seen, &mut result);
        }
    }
    if let Some(client_jar) = client_jar(paths, &details.id) {
        push(client_jar, &mut seen, &mut result);
    }
    result
}

pub fn jar_size(paths: &Paths, details: &VersionDetails) -> u64 {
    classpath(paths, details, &[], &[]).iter().map(|p| util::file_len(p)).sum()
}
