use anyhow::{bail, Result};
use serde::{Deserialize, Serialize};

#[derive(Serialize, Deserialize, Clone, Debug)]
#[serde(default)]
pub struct Settings {
    pub ram_mb: u32,
    pub min_ram_mb: u32,
    pub renderer: String,
    pub resolution_scale: f32,
    pub custom_resolution: bool,
    pub width: u32,
    pub height: u32,
    pub jvm_args: String,
    pub java_major_override: Option<u32>,
    pub runtime_manifest_url: Option<String>,
    pub auto_update: bool,
    pub show_log: bool,
    pub language: String,
    pub download_source: String,
    pub mirror_base: Option<String>,
}

impl Default for Settings {
    fn default() -> Self {
        Self {
            ram_mb: 512,
            min_ram_mb: 256,
            renderer: "auto".to_string(),
            resolution_scale: 0.85,
            custom_resolution: false,
            width: 1280,
            height: 720,
            jvm_args: String::new(),
            java_major_override: None,
            runtime_manifest_url: None,
            auto_update: true,
            show_log: true,
            language: "ru".to_string(),
            download_source: "auto".to_string(),
            mirror_base: None,
        }
    }
}

impl Settings {
    pub fn from_json(raw: &str) -> Result<Self> {
        let s: Settings = serde_json::from_str(raw)?;
        s.validate()
    }

    pub fn validate(mut self) -> Result<Self> {
        if self.ram_mb < 256 {
            bail!("RAM must be at least 256 MB");
        }
        self.min_ram_mb = self.min_ram_mb.clamp(128, self.ram_mb);
        if self.ram_mb > 4096 {
            self.ram_mb = 4096;
        }
        if !["auto", "official", "mirror"].contains(&self.download_source.as_str()) {
            self.download_source = "auto".to_string();
        }
        let renderers = ["auto", "gl4es", "angle", "zink"];
        if !renderers.contains(&self.renderer.as_str()) {
            self.renderer = "auto".to_string();
        }
        if self.resolution_scale < 0.5 || self.resolution_scale > 1.0 {
            self.resolution_scale = self.resolution_scale.clamp(0.5, 1.0);
        }
        if self.width < 320 || self.height < 240 {
            self.custom_resolution = false;
        }
        Ok(self)
    }
}
