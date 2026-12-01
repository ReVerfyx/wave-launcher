use crate::http::Client;
use crate::installer::Paths;
use crate::util;
use anyhow::{bail, Context as _, Result};
use serde::{Deserialize, Serialize};
use std::fs::File;
use std::io::copy;
use std::path::{Path, PathBuf};

fn default_format() -> String {
    "tar.xz".to_string()
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct RuntimeManifest {
    #[serde(default)]
    pub components: Vec<Component>,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct Component {
    pub id: String,
    pub kind: String,
    #[serde(default)]
    pub url: String,
    #[serde(default)]
    pub fallback: String,
    #[serde(default)]
    pub sha1: Option<String>,
    #[serde(default)]
    pub size: Option<u64>,
    #[serde(default = "default_format")]
    pub format: String,
    #[serde(default)]
    pub java_major: Option<u32>,
    #[serde(default)]
    pub arch: Option<String>,
    #[serde(default)]
    pub renderer: Option<String>,
    #[serde(default)]
    pub optional: bool,
    #[serde(default)]
    pub replaces: Vec<String>,
}

#[derive(Serialize, Deserialize, Clone, Debug, Default)]
pub struct RuntimeInfo {
    pub jre_dir: PathBuf,
    pub java_bin: PathBuf,
    pub java_major: u32,
    pub libs: Vec<PathBuf>,
    pub jars: Vec<PathBuf>,
    pub replaces: Vec<String>,
}

impl RuntimeManifest {
    pub fn from_json(raw: &str) -> Result<Self> {
        let manifest: Self = serde_json::from_str(raw).context("invalid runtime manifest")?;
        Ok(manifest)
    }

    pub fn pick_jre(&self, required: u32) -> Option<&Component> {
        let mut candidates: Vec<&Component> = self
            .components
            .iter()
            .filter(|c| c.kind == "jre" && c.arch_matches())
            .collect();
        candidates.sort_by_key(|c| c.java_major.unwrap_or(0));
        candidates
            .iter()
            .copied()
            .find(|c| c.java_major.unwrap_or(0) >= required)
            .or_else(|| candidates.last().copied())
    }
}

impl Component {
    fn arch_matches(&self) -> bool {
        match &self.arch {
            Some(arch) => arch == "arm64" || arch == "aarch64",
            None => true,
        }
    }

    fn renderer_matches(&self, selected: &str) -> bool {
        match &self.renderer {
            Some(renderer) => selected == "auto" || renderer == selected,
            None => true,
        }
    }
}

pub fn ensure(
    paths: &Paths,
    client: &Client,
    manifest: &RuntimeManifest,
    java_major: u32,
    renderer: &str,
    progress: &mut dyn FnMut(&str, u64, u64),
) -> Result<RuntimeInfo> {
    paths.ensure()?;
    util::ensure_dir(&paths.runtime())?;
    let jre = manifest
        .pick_jre(java_major)
        .context(format!("no Java {} runtime component in manifest", java_major))?;
    if !jre.url.is_empty() {
        install_component(paths, client, jre, progress)?;
    }
    let jre_dir = paths.runtime().join(util::sanitize_component(&jre.id));
    let java_bin = find_java(&jre_dir).with_context(|| format!("java binary not found in {}", jre_dir.display()))?;
    make_exec(&java_bin);

    let mut libs = Vec::new();
    let mut jars = Vec::new();
    let mut replaces = jre.replaces.clone();
    for component in &manifest.components {
        if component.kind == "jre" || !component.arch_matches() || !component.renderer_matches(renderer) {
            continue;
        }
        if component.url.is_empty() && component.optional {
            continue;
        }
        if !component.url.is_empty() {
            if let Err(e) = install_component(paths, client, component, progress) {
                if component.optional {
                    continue;
                }
                return Err(e);
            }
        }
        replaces.extend(component.replaces.clone());
        let dir = paths.runtime().join(util::sanitize_component(&component.id));
        collect_binaries(&dir, &mut libs, &mut jars);
    }
    libs.sort();
    jars.sort();
    replaces.sort();
    replaces.dedup();
    Ok(RuntimeInfo {
        jre_dir,
        java_bin,
        java_major: jre.java_major.unwrap_or(java_major),
        libs,
        jars,
        replaces,
    })
}

fn install_component(
    paths: &Paths,
    client: &Client,
    component: &Component,
    progress: &mut dyn FnMut(&str, u64, u64),
) -> Result<()> {
    if component.url.is_empty() {
        bail!("component {} has no download url", component.id);
    }
    let id = util::sanitize_component(&component.id);
    let dest = paths.runtime().join(&id);
    let marker = dest.join(".installed");
    if marker.exists() {
        progress(&format!("component:{}", id), 1, 1);
        return Ok(());
    }
    util::ensure_dir(&paths.runtime().join("downloads"))?;
    let ext = match component.format.as_str() {
        "zip" => "zip",
        "tar.gz" => "tar.gz",
        "tar.xz" => "tar.xz",
        other => other,
    };
    let archive = paths.runtime().join("downloads").join(format!("{}.{}", id, ext));
    let stage = format!("component:{}", id);
    let mut urls = vec![component.url.clone()];
    if !component.fallback.is_empty() {
        urls.push(component.fallback.clone());
    }
    let mut downloaded = Err(anyhow::anyhow!("no runtime url"));
    for url in &urls {
        match client.download(url, &archive, component.sha1.as_deref(), component.size, &mut |d, t| {
            progress(&stage, d, t)
        }) {
            Ok(()) => {
                downloaded = Ok(());
                break;
            }
            Err(e) => downloaded = Err(e),
        }
    }
    downloaded?;
    util::ensure_dir(&dest)?;
    let staging = paths.runtime().join(format!(".{}.tmp", id));
    if staging.exists() {
        let _ = std::fs::remove_dir_all(&staging);
    }
    util::ensure_dir(&staging)?;
    extract(&archive, &staging, &component.format)
        .with_context(|| format!("extracting component {}", component.id))?;
    if dest.exists() {
        let _ = std::fs::remove_dir_all(&dest);
    }
    std::fs::rename(&staging, &dest)?;
    let _ = std::fs::remove_file(&archive);
    util::write_text(&marker, &component.id)?;
    progress(&stage, 1, 1);
    Ok(())
}

fn extract(archive: &Path, dest: &Path, format: &str) -> Result<()> {
    match format {
        "tar.xz" => {
            let file = File::open(archive)?;
            let decoder = xz2::read::XzDecoder::new(file);
            let mut tar = tar::Archive::new(decoder);
            tar.set_overwrite(true);
            tar.set_preserve_permissions(true);
            tar.unpack(dest)?;
        }
        "tar.gz" => {
            let file = File::open(archive)?;
            let decoder = flate2::read::GzDecoder::new(file);
            let mut tar = tar::Archive::new(decoder);
            tar.set_overwrite(true);
            tar.set_preserve_permissions(true);
            tar.unpack(dest)?;
        }
        "zip" => {
            let mut zip = zip::ZipArchive::new(File::open(archive)?)?;
            for index in 0..zip.len() {
                let mut entry = zip.by_index(index)?;
                let relative = match entry.enclosed_name() {
                    Some(path) => path.to_path_buf(),
                    None => continue,
                };
                let out = dest.join(relative);
                if entry.is_dir() {
                    util::ensure_dir(&out)?;
                    continue;
                }
                if let Some(parent) = out.parent() {
                    util::ensure_dir(parent)?;
                }
                let mut file = File::create(&out)?;
                copy(&mut entry, &mut file)?;
                #[cfg(unix)]
                if let Some(mode) = entry.unix_mode() {
                    use std::os::unix::fs::PermissionsExt;
                    let _ = std::fs::set_permissions(&out, std::fs::Permissions::from_mode(mode));
                }
            }
        }
        other => bail!("unsupported archive format: {}", other),
    }
    Ok(())
}

fn find_java(dir: &Path) -> Option<PathBuf> {
    fn walk(dir: &Path, depth: u32) -> Option<PathBuf> {
        if depth > 5 {
            return None;
        }
        let entries = std::fs::read_dir(dir).ok()?;
        for entry in entries.flatten() {
            let path = entry.path();
            let name = entry.file_name();
            if name == "java" && path.is_file() {
                if path.parent().and_then(|p| p.file_name()).map(|n| n == "bin").unwrap_or(false) {
                    return Some(path);
                }
            }
            if path.is_dir() {
                if let Some(found) = walk(&path, depth + 1) {
                    return Some(found);
                }
            }
        }
        None
    }
    walk(dir, 0)
}

fn collect_binaries(dir: &Path, libs: &mut Vec<PathBuf>, jars: &mut Vec<PathBuf>) {
    let Ok(entries) = std::fs::read_dir(dir) else { return };
    for entry in entries.flatten() {
        let path = entry.path();
        if path.is_dir() {
            let name = entry.file_name();
            if name == "bin" {
                continue;
            }
            collect_binaries(&path, libs, jars);
        } else if let Some(ext) = path.extension().and_then(|e| e.to_str()) {
            match ext {
                "so" => libs.push(path),
                "jar" => jars.push(path),
                _ => {}
            }
        }
    }
}

fn make_exec(path: &Path) {
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        let _ = std::fs::set_permissions(path, std::fs::Permissions::from_mode(0o755));
    }
}
