use crate::util;
use anyhow::{Context as AnyhowContext, Result};
use serde::{Deserialize, Serialize};
use serde_json::Value;
use std::collections::HashMap;
use std::path::{Path, PathBuf};

#[derive(Serialize, Deserialize, Clone, Debug, Default)]
pub struct VersionDetails {
    #[serde(default)]
    pub id: String,
    #[serde(rename = "type", default)]
    pub kind: String,
    #[serde(rename = "mainClass", default)]
    pub main_class: String,
    #[serde(rename = "minecraftArguments", default)]
    pub minecraft_arguments: Option<String>,
    #[serde(default)]
    pub arguments: Option<Arguments>,
    #[serde(default)]
    pub libraries: Vec<Library>,
    #[serde(default)]
    pub downloads: VersionDownloads,
    #[serde(rename = "assetIndex", default)]
    pub asset_index: Option<AssetIndexRef>,
    #[serde(default)]
    pub assets: Option<String>,
    #[serde(rename = "javaVersion", default)]
    pub java_version: Option<JavaVersion>,
    #[serde(rename = "inheritsFrom", default)]
    pub inherits_from: Option<String>,
}

#[derive(Serialize, Deserialize, Clone, Debug, Default)]
pub struct Arguments {
    #[serde(default)]
    pub game: Vec<Value>,
    #[serde(default)]
    pub jvm: Vec<Value>,
}

#[derive(Serialize, Deserialize, Clone, Debug, Default)]
pub struct VersionDownloads {
    #[serde(default)]
    pub client: Option<Artifact>,
    #[serde(default)]
    pub server: Option<Artifact>,
}

#[derive(Serialize, Deserialize, Clone, Debug, Default)]
pub struct Artifact {
    #[serde(default)]
    pub path: Option<String>,
    #[serde(default)]
    pub sha1: Option<String>,
    #[serde(default)]
    pub size: Option<u64>,
    #[serde(default)]
    pub url: String,
}

#[derive(Serialize, Deserialize, Clone, Debug, Default)]
pub struct Downloads {
    #[serde(default)]
    pub artifact: Option<Artifact>,
    #[serde(default)]
    pub classifiers: HashMap<String, Artifact>,
}

#[derive(Serialize, Deserialize, Clone, Debug, Default)]
pub struct Library {
    pub name: String,
    #[serde(default)]
    pub url: Option<String>,
    #[serde(default)]
    pub downloads: Downloads,
    #[serde(default)]
    pub natives: HashMap<String, String>,
    #[serde(default)]
    pub rules: Vec<Rule>,
    #[serde(default)]
    pub extract: Option<Extract>,
}

#[derive(Serialize, Deserialize, Clone, Debug, Default)]
pub struct Extract {
    #[serde(default)]
    pub exclude: Vec<String>,
}

#[derive(Serialize, Deserialize, Clone, Debug, Default)]
pub struct Rule {
    #[serde(default)]
    pub action: String,
    #[serde(default)]
    pub os: Option<OsRule>,
    #[serde(default)]
    pub features: Option<HashMap<String, bool>>,
}

#[derive(Serialize, Deserialize, Clone, Debug, Default)]
pub struct OsRule {
    #[serde(default)]
    pub name: Option<String>,
    #[serde(default)]
    pub arch: Option<String>,
    #[serde(default)]
    pub version: Option<String>,
}

#[derive(Serialize, Deserialize, Clone, Debug, Default)]
pub struct AssetIndexRef {
    #[serde(default)]
    pub id: String,
    #[serde(default)]
    pub sha1: Option<String>,
    #[serde(default)]
    pub size: Option<u64>,
    #[serde(default)]
    pub url: String,
    #[serde(rename = "totalSize", default)]
    pub total_size: Option<u64>,
}

#[derive(Serialize, Deserialize, Clone, Debug, Default)]
pub struct JavaVersion {
    #[serde(rename = "majorVersion", default)]
    pub major_version: u32,
}

pub struct Context<'a> {
    pub os_name: &'a str,
    pub os_arch: &'a str,
    pub features: &'a HashMap<String, bool>,
}

fn rule_matches(rule: &Rule, ctx: &Context) -> bool {
    if let Some(os) = &rule.os {
        if let Some(name) = &os.name {
            if name != ctx.os_name {
                return false;
            }
        }
        if let Some(arch) = &os.arch {
            if arch != ctx.os_arch {
                return false;
            }
        }
        if os.version.is_some() {
            return false;
        }
    }
    if let Some(features) = &rule.features {
        for (key, want) in features {
            let has = ctx.features.get(key).copied().unwrap_or(false);
            if has != *want {
                return false;
            }
        }
    }
    true
}

pub fn allowed(rules: &[Rule], ctx: &Context) -> bool {
    if rules.is_empty() {
        return true;
    }
    let mut result = false;
    for rule in rules {
        if rule_matches(rule, ctx) {
            result = rule.action == "allow";
        }
    }
    result
}

pub fn maven_path(name: &str) -> String {
    let (coord, ext) = match name.split_once('@') {
        Some((c, e)) => (c, e),
        None => (name, "jar"),
    };
    let parts: Vec<&str> = coord.split(':').collect();
    if parts.len() < 3 {
        return format!("{}.jar", sanitize(name));
    }
    let group = parts[0].replace('.', "/");
    let artifact = parts[1];
    let version = parts[2];
    let classifier = parts.get(3).copied();
    match classifier {
        Some(c) if !c.is_empty() => format!("{}/{}/{}/{}-{}-{}.{}", group, artifact, version, artifact, version, c, ext),
        _ => format!("{}/{}/{}/{}-{}.{}", group, artifact, version, artifact, version, ext),
    }
}

fn sanitize(s: &str) -> String {
    s.chars().map(|c| if c.is_ascii_alphanumeric() { c } else { '-' }).collect()
}

impl Artifact {
    pub fn file_path(&self, fallback_name: &str) -> PathBuf {
        PathBuf::from(self.path.clone().unwrap_or_else(|| maven_path(fallback_name)))
    }
}

impl Library {
    pub fn artifact(&self) -> Option<&Artifact> {
        self.downloads.artifact.as_ref().filter(|a| !a.url.is_empty())
    }

    pub fn resolved_artifact(&self) -> Option<Artifact> {
        if let Some(artifact) = self.artifact() {
            return Some(artifact.clone());
        }
        let base = self.url.as_deref().filter(|u| !u.is_empty())?;
        let path = maven_path(&self.name);
        let base = if base.ends_with('/') { base.to_string() } else { format!("{}/", base) };
        Some(Artifact {
            path: Some(path.clone()),
            sha1: None,
            size: None,
            url: format!("{}{}", base, path),
        })
    }

    pub fn native_classifier(&self, os_name: &str) -> Option<String> {
        self.natives.get(os_name).map(|c| c.replace("${arch}", "arm64"))
    }
}

impl VersionDetails {
    pub fn java_major(&self) -> u32 {
        self.java_version.as_ref().map(|j| j.major_version).filter(|m| *m > 0).unwrap_or(8)
    }

    pub fn client_artifact(&self) -> Option<&Artifact> {
        self.downloads.client.as_ref().filter(|a| !a.url.is_empty())
    }

    pub fn asset_index_id(&self) -> String {
        self.asset_index
            .as_ref()
            .map(|a| a.id.clone())
            .or_else(|| self.assets.clone())
            .unwrap_or_else(|| "legacy".to_string())
    }
}

pub fn json_string_arg(value: &Value) -> Option<String> {
    match value {
        Value::String(s) => Some(s.clone()),
        Value::Object(map) => map.get("value").and_then(|v| match v {
            Value::String(s) => Some(s.clone()),
            Value::Array(items) => Some(items.iter().filter_map(|i| i.as_str()).collect::<Vec<_>>().join(" ")),
            _ => None,
        }),
        _ => None,
    }
}

pub fn value_allowed(value: &Value, ctx: &Context) -> bool {
    match value {
        Value::Object(map) => match map.get("rules") {
            Some(Value::Array(items)) => {
                let rules: Vec<Rule> = items
                    .iter()
                    .filter_map(|r| serde_json::from_value::<Rule>(r.clone()).ok())
                    .collect();
                allowed(&rules, ctx)
            }
            _ => true,
        },
        _ => true,
    }
}

pub fn load_chain(root: &Path, id: &str) -> Result<VersionDetails> {
    let mut chain = Vec::new();
    let mut current = id.to_string();
    for _ in 0..4 {
        let path = root.join("versions").join(&current).join(format!("{}.json", current));
        let details: VersionDetails = util::read_json(&path)
            .with_context(|| format!("version {} is not installed", current))?;
        let next = details.inherits_from.clone();
        chain.push(details);
        match next {
            Some(parent) => current = parent,
            None => break,
        }
    }
    chain.reverse();
    let mut merged = VersionDetails::default();
    for (index, details) in chain.into_iter().enumerate() {
        if index == 0 {
            merged = details;
            continue;
        }
        merged.id = details.id.clone();
        if !details.main_class.is_empty() {
            merged.main_class = details.main_class.clone();
        }
        if !details.kind.is_empty() {
            merged.kind = details.kind.clone();
        }
        merged.libraries.extend(details.libraries);
        if let Some(args) = details.arguments {
            let target = merged.arguments.get_or_insert_with(Arguments::default);
            target.game.extend(args.game);
            target.jvm.extend(args.jvm);
        }
        if details.minecraft_arguments.is_some() {
            merged.minecraft_arguments = details.minecraft_arguments;
        }
        if details.asset_index.is_some() {
            merged.asset_index = details.asset_index;
        }
        if details.assets.is_some() {
            merged.assets = details.assets;
        }
        if details.java_version.is_some() {
            merged.java_version = details.java_version;
        }
        if details.downloads.client.is_some() {
            merged.downloads.client = details.downloads.client;
        }
    }
    merged.id = id.to_string();
    Ok(merged)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn maven_paths() {
        assert_eq!(maven_path("org.ow2.asm:asm:9.6"), "org/ow2/asm/asm/9.6/asm-9.6.jar");
        assert_eq!(
            maven_path("org.lwjgl:lwjgl:3.3.3:natives-linux"),
            "org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-linux.jar"
        );
    }

    #[test]
    fn rule_evaluation() {
        let mut features = HashMap::new();
        {
            let ctx = Context { os_name: "linux", os_arch: "aarch64", features: &features };
            let rules: Vec<Rule> = serde_json::from_str(r#"[{"action":"allow"},{"action":"disallow","os":{"name":"osx"}}]"#).unwrap();
            assert!(allowed(&rules, &ctx));
        }
        features.insert("is_demo_user".to_string(), true);
        let ctx = Context { os_name: "linux", os_arch: "aarch64", features: &features };
        let rules: Vec<Rule> = serde_json::from_str(r#"[{"action":"allow","features":{"is_demo_user":true}}]"#).unwrap();
        assert!(allowed(&rules, &ctx));
    }
}
