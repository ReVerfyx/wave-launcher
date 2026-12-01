use anyhow::{bail, Context, Result};
use crate::util;
use serde::de::DeserializeOwned;
use std::fs::File;
use std::io::{Read, Write};
use std::path::Path;
use std::time::Duration;

pub struct Client {
    agent: ureq::Agent,
}

impl Client {
    pub fn new() -> Self {
        let agent = ureq::AgentBuilder::new()
            .user_agent(crate::USER_AGENT)
            .timeout_connect(Duration::from_secs(20))
            .timeout_read(Duration::from_secs(60))
            .redirects(5)
            .build();
        Self { agent }
    }

    fn retry<T>(&self, mut f: impl FnMut() -> Result<T>) -> Result<T> {
        let mut last = Err(anyhow::anyhow!("request failed"));
        for attempt in 0..4u32 {
            match f() {
                Ok(v) => return Ok(v),
                Err(e) => {
                    last = Err(e);
                    if attempt < 3 {
                        std::thread::sleep(Duration::from_millis(300 * (attempt as u64 + 1)));
                    }
                }
            }
        }
        last
    }

    pub fn get_string(&self, url: &str) -> Result<String> {
        self.retry(|| {
            let resp = self.agent.get(url).call().with_context(|| format!("GET {}", url))?;
            resp.into_string().context("reading response body")
        })
    }

    pub fn get_json<T: DeserializeOwned>(&self, url: &str) -> Result<T> {
        let body = self.get_string(url)?;
        serde_json::from_str(&body).with_context(|| format!("parsing JSON from {}", url))
    }

    pub fn download(
        &self,
        url: &str,
        dest: &Path,
        sha1: Option<&str>,
        expected_size: Option<u64>,
        progress: &mut dyn FnMut(u64, u64),
    ) -> Result<()> {
        if dest.exists() {
            let ok = match sha1 {
                Some(want) => util::sha1_file(dest).map(|got| got.eq_ignore_ascii_case(want)).unwrap_or(false),
                None => expected_size.map(|s| util::file_len(dest) == s).unwrap_or(true),
            };
            if ok {
                let size = expected_size.unwrap_or_else(|| util::file_len(dest));
                progress(size, size);
                return Ok(());
            }
            let _ = std::fs::remove_file(dest);
        }
        if let Some(parent) = dest.parent() {
            util::ensure_dir(parent)?;
        }
        let tmp = util::tmp_path(dest);
        self.retry(|| {
            progress(0, expected_size.unwrap_or(0));
            let resp = self.agent.get(url).call().with_context(|| format!("GET {}", url))?;
            let total = resp
                .header("content-length")
                .and_then(|s| s.parse::<u64>().ok())
                .or(expected_size)
                .unwrap_or(0);
            let mut reader = resp.into_reader();
            let mut file = File::create(&tmp).with_context(|| format!("creating {}", tmp.display()))?;
            let mut done: u64 = 0;
            let mut buf = [0u8; 64 * 1024];
            loop {
                let n = reader.read(&mut buf)?;
                if n == 0 {
                    break;
                }
                file.write_all(&buf[..n])?;
                done += n as u64;
                progress(done, total);
            }
            file.flush()?;
            file.sync_all()?;
            drop(file);
            if let Some(want) = sha1 {
                let got = util::sha1_file(&tmp)?;
                if !got.eq_ignore_ascii_case(want) {
                    bail!("checksum mismatch for {}: got {}", url, got);
                }
            }
            std::fs::rename(&tmp, dest)?;
            Ok(())
        })
    }

    pub fn download_file(&self, url: &str, dest: &Path) -> Result<()> {
        let mut ignore = |_: u64, _: u64| {};
        self.download(url, dest, None, None, &mut ignore)
    }
}
