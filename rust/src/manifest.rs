use crate::http::Client;
use crate::util;
use anyhow::Result;
use serde::{Deserialize, Serialize};
use std::path::Path;

pub const MANIFEST_URL: &str = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct VersionManifest {
    pub latest: Latest,
    #[serde(default)]
    pub versions: Vec<Entry>,
}

#[derive(Serialize, Deserialize, Clone, Debug, Default)]
pub struct Latest {
    #[serde(default)]
    pub release: String,
    #[serde(default)]
    pub snapshot: String,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct Entry {
    pub id: String,
    #[serde(rename = "type", default)]
    pub kind: String,
    pub url: String,
    #[serde(default)]
    pub time: String,
    #[serde(rename = "releaseTime", default)]
    pub release_time: String,
    #[serde(default)]
    pub sha1: Option<String>,
}

impl VersionManifest {
    pub fn load(client: &Client, cache: &Path, force: bool) -> Result<Self> {
        let is_fresh = cache
            .metadata()
            .and_then(|m| m.modified())
            .ok()
            .and_then(|t| t.elapsed().ok())
            .map(|d| d.as_secs() < 6 * 3600)
            .unwrap_or(false);
        if !force && is_fresh {
            if let Ok(cached) = util::read_json::<Self>(cache) {
                return Ok(cached);
            }
        }
        match client.get_json::<Self>(MANIFEST_URL) {
            Ok(m) => {
                let _ = util::write_json(cache, &m);
                Ok(m)
            }
            Err(e) => {
                if let Ok(m) = client.get_json_direct::<Self>(MANIFEST_URL) {
                    let _ = util::write_json(cache, &m);
                    return Ok(m);
                }
                if cache.exists() {
                    util::read_json(cache)
                } else {
                    Err(e)
                }
            }
        }
    }

    pub fn find(&self, id: &str) -> Option<&Entry> {
        self.versions.iter().find(|v| v.id == id)
    }
}
