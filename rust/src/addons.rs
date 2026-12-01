use crate::http::{self, Client};
use crate::installer::Paths;
use crate::util;
use anyhow::{bail, Context, Result};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::path::{Path, PathBuf};

const FABRIC_META: &str = "https://meta.fabricmc.net";
const MODRINTH: &str = "https://api.modrinth.com";

fn kind_dir(base: &Path, kind: &str) -> PathBuf {
    let dir = match kind {
        "shader" | "shaderpack" | "shaderpacks" => base.join("shaderpacks"),
        "resourcepack" | "resourcepacks" => base.join("resourcepacks"),
        "world" | "saves" => base.join("saves"),
        _ => base.join("mods"),
    };
    dir
}

fn safe_name(name: &str) -> String {
    let cleaned: String = name
        .chars()
        .map(|c| if c.is_ascii_alphanumeric() || "._-+ ()[]".contains(c) { c } else { '_' })
        .collect();
    let trimmed = cleaned.trim().trim_matches('.').to_string();
    if trimmed.is_empty() {
        "download".to_string()
    } else {
        trimmed
    }
}

#[derive(Serialize)]
pub struct AddonFile {
    pub name: String,
    pub path: String,
    pub size: u64,
}

pub fn list(base: &Path, kind: &str) -> Result<Vec<AddonFile>> {
    let dir = kind_dir(base, kind);
    let mut out = Vec::new();
    if !dir.exists() {
        return Ok(out);
    }
    for entry in std::fs::read_dir(&dir)? {
        let entry = entry?;
        let path = entry.path();
        if !path.is_file() {
            continue;
        }
        let name = entry.file_name().to_string_lossy().to_string();
        if !(name.ends_with(".jar") || name.ends_with(".zip") || name.ends_with(".mrpack")) {
            continue;
        }
        out.push(AddonFile {
            name,
            path: path.display().to_string(),
            size: util::file_len(&path),
        });
    }
    out.sort_by(|a, b| a.name.to_lowercase().cmp(&b.name.to_lowercase()));
    Ok(out)
}

pub fn delete(path: &Path) -> Result<()> {
    if path.exists() {
        std::fs::remove_file(path)?;
    }
    Ok(())
}

pub fn search(
    client: &Client,
    query: &str,
    project_type: &str,
    source: &str,
    api_key: &str,
    loader: &str,
    game_version: &str,
    offset: u32,
    limit: u32,
) -> Result<Value> {
    if source == "curseforge" {
        return search_curse(client, api_key, query, project_type, loader, game_version, offset, limit);
    }
    let mut facets: Vec<String> = vec![format!("[\"project_type:{}\"]", project_type)];
    if project_type == "mod" && !loader.is_empty() && loader != "any" {
        facets.push(format!("[\"categories:{}\"]", loader));
    }
    if !game_version.is_empty() {
        facets.push(format!("[\"versions:{}\"]", game_version));
    }
    let facets = format!("[{}]", facets.join(","));
    let url = format!(
        "{}/v2/search?query={}&facets={}&limit={}&offset={}",
        MODRINTH,
        urlencode(query),
        urlencode(&facets),
        limit.min(50),
        offset
    );
    let value: Value = client.get_json(&url)?;
    let hits = value.get("hits").and_then(|h| h.as_array()).cloned().unwrap_or_default();
    let mut items = Vec::new();
    for hit in hits {
        let project_id = hit.get("project_id").and_then(|v| v.as_str()).unwrap_or("").to_string();
        if project_id.is_empty() {
            continue;
        }
        items.push(json!({
            "id": project_id,
            "slug": hit.get("slug").cloned().unwrap_or(Value::Null),
            "title": hit.get("title").cloned().unwrap_or(Value::Null),
            "description": hit.get("description").cloned().unwrap_or(Value::Null),
            "author": hit.get("author").cloned().unwrap_or(Value::Null),
            "downloads": hit.get("downloads").cloned().unwrap_or(Value::Null),
            "icon_url": hit.get("icon_url").cloned().unwrap_or(Value::Null),
            "follows": hit.get("follows").cloned().unwrap_or(Value::Null),
            "categories": hit.get("categories").cloned().unwrap_or(Value::Null),
        }));
    }
    let total = value.get("total_hits").cloned().unwrap_or(json!(items.len()));
    Ok(json!({ "total": total, "hits": items }))
}

fn urlencode(raw: &str) -> String {
    let mut out = String::new();
    for byte in raw.bytes() {
        match byte {
            b'a'..=b'z' | b'A'..=b'Z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => out.push(byte as char),
            _ => out.push_str(&format!("%{:02X}", byte)),
        }
    }
    out
}

#[derive(Deserialize)]
struct ModrinthVersion {
    #[serde(default)]
    id: String,
    #[serde(default)]
    name: String,
    #[serde(default)]
    version_number: String,
    #[serde(default)]
    files: Vec<ModrinthFile>,
}

#[derive(Deserialize)]
struct ModrinthFile {
    #[serde(default)]
    url: String,
    #[serde(default)]
    filename: String,
    #[serde(default)]
    size: u64,
    #[serde(default)]
    primary: bool,
    #[serde(default)]
    hashes: Value,
}

pub fn install_project(
    client: &Client,
    base: &Path,
    project_id: &str,
    kind: &str,
    source: &str,
    api_key: &str,
    game_version: &str,
    loader: &str,
) -> Result<Value> {
    if source == "curseforge" {
        return install_curse(client, base, project_id, kind, api_key, game_version, loader);
    }
    let mut url = format!("{}/v2/project/{}/version", MODRINTH, project_id);
    let mut sep = '?';
    if kind == "mod" {
        if !loader.is_empty() && loader != "any" {
            url.push_str(&format!("{}loaders={}", sep, urlencode(&format!("[\"{}\"]", loader))));
            sep = '&';
        }
        if !game_version.is_empty() {
            url.push_str(&format!("{}game_versions={}", sep, urlencode(&format!("[\"{}\"]", game_version))));
        }
    }
    let versions: Vec<ModrinthVersion> = client.get_json(&url).context("Modrinth versions request failed")?;
    let version = versions.into_iter().next().context("no compatible file found")?;
    let file = version
        .files
        .iter()
        .find(|f| f.primary)
        .or_else(|| version.files.first())
        .context("release has no files")?;
    if file.url.is_empty() {
        bail!("wrong file url");
    }
    let dir = kind_dir(base, kind);
    util::ensure_dir(&dir)?;
    let name = if file.filename.is_empty() {
        safe_name(&format!("{}-{}", project_id, version.id))
    } else {
        safe_name(&file.filename)
    };
    let dest = dir.join(&name);
    let sha1 = file
        .hashes
        .get("sha1")
        .and_then(|v| v.as_str())
        .map(|s| s.to_string());
    let size = if file.size > 0 { Some(file.size) } else { None };
    let mut ignore = |_: u64, _: u64| {};
    client.download(&file.url, &dest, sha1.as_deref(), size, &mut ignore)?;
    Ok(json!({
        "name": name,
        "path": dest.display().to_string(),
        "version": version.version_number,
        "title": version.name,
        "kind": kind,
    }))
}

pub fn install_zip(client: &Client, base: &Path, url: &str, kind: &str, name: Option<&str>) -> Result<Value> {
    let dir = kind_dir(base, kind);
    util::ensure_dir(&dir)?;
    let filename = name
        .map(|s| s.to_string())
        .or_else(|| url.rsplit('/').next().map(|s| s.split('?').next().unwrap_or(s).to_string()))
        .unwrap_or_else(|| "pack.zip".to_string());
    let mut filename = safe_name(&filename);
    if !(filename.ends_with(".zip") || filename.ends_with(".jar") || filename.ends_with(".mrpack")) {
        filename.push_str(".zip");
    }
    let dest = dir.join(&filename);
    client.download_file(url, &dest)?;
    let is_zip = dest.extension().map(|e| e == "zip" || e == "mrpack").unwrap_or(false);
    if is_zip {
        let target = match kind {
            "shader" | "shaderpack" | "shaderpacks" => base.join("shaderpacks").join(filename.trim_end_matches(".zip")),
            "resourcepack" | "resourcepacks" => base.join("resourcepacks").join(filename.trim_end_matches(".zip")),
            _ => base.join("mods"),
        };
        if kind != "mod" {
            util::ensure_dir(&target)?;
            let _ = extract_zip(&dest, &target);
        }
    }
    Ok(json!({
        "name": filename,
        "path": dest.display().to_string(),
        "kind": kind,
    }))
}

fn extract_zip(archive: &Path, dest: &Path) -> Result<()> {
    let mut zip = zip::ZipArchive::new(std::fs::File::open(archive)?)?;
    for index in 0..zip.len() {
        let mut entry = zip.by_index(index)?;
        let Some(relative) = entry.enclosed_name() else { continue };
        let out = dest.join(relative);
        if entry.is_dir() {
            util::ensure_dir(&out)?;
            continue;
        }
        if let Some(parent) = out.parent() {
            util::ensure_dir(parent)?;
        }
        let mut file = std::fs::File::create(&out)?;
        std::io::copy(&mut entry, &mut file)?;
    }
    Ok(())
}

fn cf_class(kind: &str) -> u32 {
    match kind {
        "shader" | "shaderpack" | "shaderpacks" => 6552,
        "resourcepack" | "resourcepacks" => 12,
        _ => 6,
    }
}

fn cf_loader(loader: &str) -> Option<u32> {
    match loader {
        "fabric" => Some(4),
        "forge" => Some(1),
        "quilt" => Some(5),
        "neoforge" => Some(6),
        _ => None,
    }
}

fn cf_get(client: &Client, key: &str, url: &str) -> Result<Value> {
    if key.trim().is_empty() {
        bail!("CurseForge API key не задан (Настройки → Загрузки)");
    }
    client.get_json_auth(url, "x-api-key", key.trim())
}

pub fn search_curse(
    client: &Client,
    key: &str,
    query: &str,
    project_type: &str,
    loader: &str,
    game_version: &str,
    offset: u32,
    limit: u32,
) -> Result<Value> {
    let mut url = format!(
        "{}/v1/mods/search?gameId=432&classId={}&searchFilter={}&index={}&pageSize={}&sortField=6&sortOrder=desc",
        MODRINTH.replace("api.modrinth.com", "api.curseforge.com"),
        cf_class(project_type),
        urlencode(query),
        offset,
        limit.min(50)
    );
    if !game_version.is_empty() {
        url.push_str(&format!("&gameVersion={}", urlencode(game_version)));
    }
    if project_type == "mod" {
        if let Some(kind) = cf_loader(loader) {
            url.push_str(&format!("&modLoaderType={}", kind));
        }
    }
    let value = cf_get(client, key, &url)?;
    let data = value.get("data").and_then(|v| v.as_array()).cloned().unwrap_or_default();
    let mut items = Vec::new();
    for hit in data {
        let id = hit.get("id").and_then(|v| v.as_i64()).unwrap_or(0);
        if id == 0 {
            continue;
        }
        let author = hit
            .get("authors")
            .and_then(|v| v.as_array())
            .and_then(|a| a.first())
            .and_then(|a| a.get("name"))
            .and_then(|v| v.as_str())
            .unwrap_or("");
        let icon = hit
            .get("logo")
            .and_then(|v| v.get("thumbnailUrl"))
            .and_then(|v| v.as_str())
            .unwrap_or("");
        let cats: Vec<String> = hit
            .get("categories")
            .and_then(|v| v.as_array())
            .map(|a| {
                a.iter()
                    .filter_map(|c| c.get("name").and_then(|n| n.as_str()).map(|s| s.to_string()))
                    .collect()
            })
            .unwrap_or_default();
        items.push(json!({
            "id": id.to_string(),
            "title": hit.get("name").cloned().unwrap_or(Value::Null),
            "description": hit.get("summary").cloned().unwrap_or(Value::Null),
            "author": author,
            "downloads": hit.get("downloadCount").cloned().unwrap_or(Value::Null),
            "icon_url": icon,
            "categories": cats,
        }));
    }
    let total = value
        .get("pagination")
        .and_then(|p| p.get("totalCount"))
        .cloned()
        .unwrap_or(json!(items.len()));
    Ok(json!({ "total": total, "hits": items }))
}

pub fn install_curse(
    client: &Client,
    base: &Path,
    project_id: &str,
    kind: &str,
    key: &str,
    game_version: &str,
    loader: &str,
) -> Result<Value> {
    let mut url = format!(
        "{}/v1/mods/{}/files?pageSize=20",
        MODRINTH.replace("api.modrinth.com", "api.curseforge.com"),
        project_id
    );
    if !game_version.is_empty() {
        url.push_str(&format!("&gameVersion={}", urlencode(game_version)));
    }
    if kind == "mod" {
        if let Some(kind) = cf_loader(loader) {
            url.push_str(&format!("&modLoaderType={}", kind));
        }
    }
    let value = cf_get(client, key, &url)?;
    let files = value.get("data").and_then(|v| v.as_array()).cloned().unwrap_or_default();
    let file = files
        .iter()
        .find(|f| f.get("downloadUrl").and_then(|v| v.as_str()).map(|s| !s.is_empty()).unwrap_or(false))
        .context("CurseForge: нет файла с доступным downloadUrl")?;
    let download = file.get("downloadUrl").and_then(|v| v.as_str()).unwrap_or("");
    let name = file.get("fileName").and_then(|v| v.as_str()).unwrap_or("mod.jar");
    let size = file.get("fileLength").and_then(|v| v.as_u64());
    let sha1 = file
        .get("hashes")
        .and_then(|v| v.as_array())
        .and_then(|a| a.iter().find(|h| h.get("algo").and_then(|v| v.as_u64()) == Some(1)))
        .and_then(|h| h.get("value"))
        .and_then(|v| v.as_str());
    let dir = kind_dir(base, kind);
    util::ensure_dir(&dir)?;
    let dest = dir.join(safe_name(name));
    let mut ignore = |_: u64, _: u64| {};
    client.download(download, &dest, sha1, size, &mut ignore)?;
    Ok(json!({
        "name": safe_name(name),
        "path": dest.display().to_string(),
        "kind": kind,
        "version": file.get("displayName").cloned().unwrap_or(Value::Null),
    }))
}

#[derive(Deserialize)]
struct FabricLoaderEntry {
    loader: FabricLoader,
}

#[derive(Deserialize)]
struct FabricLoader {
    #[serde(default)]
    version: String,
    #[serde(default)]
    stable: bool,
}

pub fn fabric_install(paths: &Paths, client: &Client, game_version: &str, loader_version: Option<&str>) -> Result<Value> {
    let loader = match loader_version.filter(|s| !s.is_empty()) {
        Some(v) => v.to_string(),
        None => {
            let url = format!("{}/v2/versions/loader/{}", FABRIC_META, game_version);
            let list: Vec<FabricLoaderEntry> = client.get_json(&url).context("Fabric loader list request failed")?;
            let chosen = list
                .iter()
                .find(|e| e.loader.stable)
                .or_else(|| list.first())
                .context("no Fabric loader for this version")?;
            chosen.loader.version.clone()
        }
    };
    if loader.is_empty() {
        bail!("fabric loader version is empty");
    }
    let profile_url = format!("{}/v2/versions/loader/{}/{}/profile/json", FABRIC_META, game_version, loader);
    let profile_text = client.get_string(&profile_url).context("Fabric profile request failed")?;
    let mut profile: Value = serde_json::from_str(&profile_text).context("invalid Fabric profile")?;
    let id = format!("fabric-loader-{}-{}", loader, game_version);
    profile["id"] = json!(id);
    profile["inheritsFrom"] = json!(game_version);
    if let Some(libs) = profile.get("libraries").and_then(|v| v.as_array()).cloned() {
        let mut ignore = |_: u64, _: u64| {};
        for lib in libs {
            let Some(name) = lib.get("name").and_then(|v| v.as_str()) else { continue };
            let rel = crate::version::maven_path(name);
            let base = lib.get("url").and_then(|v| v.as_str()).unwrap_or("https://maven.fabricmc.net/");
            let url = format!("{}/{}", base.trim_end_matches('/'), rel);
            let dest = paths.libraries().join(&rel);
            let sha1 = lib.get("sha1").and_then(|v| v.as_str());
            let size = lib.get("size").and_then(|v| v.as_u64());
            client.download(&url, &dest, sha1, size, &mut ignore)?;
        }
    }
    let dir = paths.versions().join(&id);
    util::ensure_dir(&dir)?;
    util::write_json(&dir.join(format!("{}.json", id)), &profile)?;
    let info = crate::installer::InstalledInfo {
        id: id.clone(),
        kind: "fabric".to_string(),
        installed_at: std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_secs())
            .unwrap_or(0),
        java_major: crate::version::load_chain(&paths.root, game_version)?.java_major(),
        release_time: None,
    };
    util::write_json(&dir.join("installed.json"), &info)?;
    Ok(json!({ "id": id, "loader": loader, "game": game_version }))
}

pub fn client_for_manifest() -> Client {
    Client::new()
}

pub fn mirror_base() -> String {
    http::mirror_base()
}
