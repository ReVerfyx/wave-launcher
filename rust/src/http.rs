use anyhow::{Context, Result};
use crate::util;
use serde::de::DeserializeOwned;
use std::fs::{File, OpenOptions};
use std::io::{Read, Seek, SeekFrom, Write};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicU64, AtomicUsize, Ordering};
use std::sync::{Arc, RwLock};
use std::time::Duration;

pub const DEFAULT_MIRROR: &str = "https://2.26.85.86/mc";

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Source {
    Official,
    Mirror,
    Auto,
}

impl Source {
    pub fn parse(s: &str) -> Self {
        match s {
            "official" => Source::Official,
            "mirror" => Source::Mirror,
            _ => Source::Auto,
        }
    }
}

struct MirrorCfg {
    source: Source,
    base: String,
}

static MIRROR: RwLock<MirrorCfg> = RwLock::new(MirrorCfg {
    source: Source::Auto,
    base: String::new(),
});

static OFFICIAL_DOWN: AtomicBool = AtomicBool::new(false);

pub fn set_mirror(source: &str, base: Option<&str>) {
    let base = base
        .map(str::trim)
        .filter(|b| b.starts_with("https://") || b.starts_with("http://"))
        .map(|b| b.trim_end_matches('/').to_string())
        .unwrap_or_else(|| DEFAULT_MIRROR.to_string());
    if let Ok(mut slot) = MIRROR.write() {
        *slot = MirrorCfg { source: Source::parse(source), base };
    }
}

pub fn mirror_base() -> String {
    let guard = MIRROR.read().ok();
    match guard {
        Some(g) if !g.base.is_empty() => g.base.clone(),
        _ => DEFAULT_MIRROR.to_string(),
    }
}

fn cfg() -> (Source, String) {
    let guard = MIRROR.read().ok();
    match guard {
        Some(g) => (g.source, if g.base.is_empty() { DEFAULT_MIRROR.to_string() } else { g.base.clone() }),
        None => (Source::Auto, DEFAULT_MIRROR.to_string()),
    }
}

pub fn mirror_url(url: &str, base: &str) -> Option<String> {
    let (kind, rest) = if let Some(r) = url.strip_prefix("https://launchermeta.mojang.com/") {
        ("meta", r)
    } else if let Some(r) = url.strip_prefix("https://launcher.mojang.com/") {
        ("meta", r)
    } else if let Some(r) = url.strip_prefix("https://piston-meta.mojang.com/") {
        ("piston-meta", r)
    } else if let Some(r) = url.strip_prefix("https://piston-data.mojang.com/") {
        ("piston-data", r)
    } else if let Some(r) = url.strip_prefix("https://resources.download.minecraft.net/") {
        ("resources", r)
    } else if let Some(r) = url.strip_prefix("https://libraries.minecraft.net/") {
        ("libraries", r)
    } else if let Some(r) = url.strip_prefix("https://api.modrinth.com/") {
        ("mods", r)
    } else if let Some(r) = url.strip_prefix("https://cdn.modrinth.com/") {
        ("cdn", r)
    } else if let Some(r) = url.strip_prefix("https://api.curseforge.com/") {
        ("cf", r)
    } else if let Some(r) = url.strip_prefix("https://mediafilez.forgecdn.net/") {
        ("cfcdn", r)
    } else if let Some(r) = url.strip_prefix("https://edge.forgecdn.net/") {
        ("cfcdn", r)
    } else if let Some(r) = url.strip_prefix("https://meta.fabricmc.net/") {
        ("fabric", r)
    } else if let Some(r) = url.strip_prefix("https://maven.fabricmc.net/") {
        ("maven", r)
    } else if let Some(r) = url.strip_prefix("https://session.minecraft.net/") {
        ("session", r)
    } else {
        return None;
    };
    Some(format!("{}/{}/{}", base.trim_end_matches('/'), kind, rest))
}

fn candidates(url: &str) -> Vec<String> {
    let (source, base) = cfg();
    let mirrored = mirror_url(url, &base);
    let mut out = Vec::new();
    let push = |out: &mut Vec<String>, s: String| {
        if !out.contains(&s) {
            out.push(s);
        }
    };
    match source {
        Source::Official => push(&mut out, url.to_string()),
        Source::Mirror => {
            push(&mut out, mirrored.clone().unwrap_or_else(|| url.to_string()));
            push(&mut out, url.to_string());
        }
        Source::Auto => {
            if mirrored.is_none() || !OFFICIAL_DOWN.load(Ordering::Relaxed) {
                push(&mut out, url.to_string());
            }
            if let Some(m) = mirrored {
                push(&mut out, m);
            }
        }
    }
    out
}

pub struct Client {
    agent: ureq::Agent,
}

#[derive(Clone)]
pub struct Job {
    pub url: String,
    pub dest: PathBuf,
    pub sha1: Option<String>,
    pub size: Option<u64>,
}

impl Client {
    pub fn new() -> Self {
        let agent = ureq::AgentBuilder::new()
            .user_agent(crate::USER_AGENT)
            .timeout_connect(Duration::from_secs(6))
            .timeout_read(Duration::from_secs(30))
            .timeout_write(Duration::from_secs(30))
            .redirects(5)
            .build();
        Self { agent }
    }

    fn get(&self, url: &str) -> Result<ureq::Response> {
        let mut last = anyhow::anyhow!("request failed");
        for (i, candidate) in candidates(url).into_iter().enumerate() {
            let attempts = if i == 0 && !OFFICIAL_DOWN.load(Ordering::Relaxed) { 2 } else { 3 };
            for attempt in 0..attempts {
                match self.agent.get(&candidate).set("Accept-Encoding", "identity").call() {
                    Ok(resp) => {
                        if i > 0 || candidate != url {
                            OFFICIAL_DOWN.store(true, Ordering::Relaxed);
                        } else {
                            OFFICIAL_DOWN.store(false, Ordering::Relaxed);
                        }
                        return Ok(resp);
                    }
                    Err(e) => {
                        last = e.into();
                        if attempt + 1 < attempts {
                            std::thread::sleep(Duration::from_millis(200 * (attempt as u64 + 1)));
                        }
                    }
                }
            }
        }
        Err(last).with_context(|| format!("GET {}", url))
    }

    pub fn probe(&self, url: &str) -> bool {
        let (source, base) = cfg();
        let target = if source == Source::Mirror {
            mirror_url(url, &base).unwrap_or_else(|| url.to_string())
        } else {
            url.to_string()
        };
        self.agent
            .head(&target)
            .timeout(Duration::from_secs(4))
            .call()
            .is_ok()
    }

    pub fn get_string(&self, url: &str) -> Result<String> {
        let resp = self.get(url)?;
        resp.into_string().context("reading response body")
    }

    pub fn get_json<T: DeserializeOwned>(&self, url: &str) -> Result<T> {
        let body = self.get_string(url)?;
        serde_json::from_str(&body).with_context(|| format!("parsing JSON from {}", url))
    }

    pub fn get_json_direct<T: DeserializeOwned>(&self, url: &str) -> Result<T> {
        let resp = self
            .agent
            .get(url)
            .set("Accept", "application/json")
            .call()
            .with_context(|| format!("GET {}", url))?;
        let body = resp.into_string().context("reading response body")?;
        serde_json::from_str(&body).with_context(|| format!("parsing JSON from {}", url))
    }

    pub fn get_json_auth<T: DeserializeOwned>(&self, url: &str, header: &str, value: &str) -> Result<T> {
        let (_, base) = cfg();
        let target = mirror_url(url, &base).unwrap_or_else(|| url.to_string());
        let resp = self
            .agent
            .get(&target)
            .set(header, value)
            .set("Accept", "application/json")
            .call()
            .with_context(|| format!("GET {}", url))?;
        let body = resp.into_string().context("reading response body")?;
        serde_json::from_str(&body).with_context(|| format!("parsing JSON from {}", url))
    }

    fn stream_to(
        &self,
        url: &str,
        part: &Path,
        offset: u64,
        expected: Option<u64>,
        progress: &mut dyn FnMut(u64, u64),
    ) -> Result<u64> {
        let mut req = self.agent.get(url).set("Accept-Encoding", "identity");
        if offset > 0 {
            req = req.set("Range", &format!("bytes={}-", offset));
        }
        let resp = req.call().with_context(|| format!("GET {}", url))?;
        let partial = resp.status() == 206;
        let base = if partial { offset } else { 0 };
        if partial && offset > 0 {
            if let Some(m) = mirror_url(url, &mirror_base()) {
                if url != m {
                    OFFICIAL_DOWN.store(true, Ordering::Relaxed);
                }
            }
        }
        let remaining = resp
            .header("content-length")
            .and_then(|s| s.parse::<u64>().ok())
            .unwrap_or(0);
        let total = expected
            .unwrap_or(base + remaining)
            .max(base + remaining);
        let mut file = if partial && part.exists() {
            let mut f = OpenOptions::new().append(true).open(part)?;
            f.seek(SeekFrom::End(0))?;
            f
        } else {
            File::create(part)?
        };
        let mut reader = resp.into_reader();
        let mut done = base;
        let mut buf = vec![0u8; 256 * 1024];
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
        Ok(done)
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
        let part = dest.with_extension("wavepart");
        if let Some(parent) = part.parent() {
            util::ensure_dir(parent)?;
        }
        let mut last = anyhow::anyhow!("download failed");
        for attempt in 0..5u32 {
            let offset = util::file_len(&part);
            match self.stream_to(url, &part, offset, expected_size, progress) {
                Ok(done) => {
                    if let Some(size) = expected_size {
                        if size > 0 && done != size {
                            last = anyhow::anyhow!("size mismatch for {}: got {} want {}", url, done, size);
                            std::thread::sleep(Duration::from_millis(300 * (attempt as u64 + 1)));
                            continue;
                        }
                    }
                    if let Some(want) = sha1 {
                        let got = util::sha1_file(&part)?;
                        if !got.eq_ignore_ascii_case(want) {
                            last = anyhow::anyhow!("checksum mismatch for {}: got {}", url, got);
                            let _ = std::fs::remove_file(&part);
                            std::thread::sleep(Duration::from_millis(300 * (attempt as u64 + 1)));
                            continue;
                        }
                    }
                    std::fs::rename(&part, dest)?;
                    let size = expected_size.unwrap_or(done);
                    progress(size, size);
                    return Ok(());
                }
                Err(e) => {
                    last = e;
                    if attempt + 1 < 5 {
                        std::thread::sleep(Duration::from_millis(300 * (attempt as u64 + 1)));
                    }
                }
            }
        }
        Err(last).with_context(|| format!("downloading {}", url))
    }

    pub fn upload_log(&self, text: &str) -> Option<String> {
        self.upload_log_result(text).ok()
    }

    pub fn upload_log_result(&self, text: &str) -> Result<String> {
        let base = mirror_base();
        let base = if base.starts_with("https://") || base.starts_with("http://") {
            base
        } else {
            DEFAULT_MIRROR.to_string()
        };
        let url = format!("{}/log", base.trim_end_matches('/'));
        let resp = self
            .agent
            .post(&url)
            .timeout(Duration::from_secs(25))
            .send_bytes(text.as_bytes())
            .with_context(|| format!("POST {}", url))?;
        let body = resp.into_string().context("reading log response")?;
        let value: serde_json::Value = serde_json::from_str(&body)
            .with_context(|| format!("parsing log response: {}", body.chars().take(120).collect::<String>()))?;
        value
            .get("url")
            .and_then(|v| v.as_str())
            .map(|s| s.to_string())
            .context("log response has no url")
    }

    pub fn download_file(&self, url: &str, dest: &Path) -> Result<()> {
        let mut ignore = |_: u64, _: u64| {};
        self.download(url, dest, None, None, &mut ignore)
    }

    pub fn parallel(
        &self,
        jobs: Vec<Job>,
        threads: usize,
        progress: &mut dyn FnMut(u64, u64),
    ) -> Result<()> {
        if jobs.is_empty() {
            return Ok(());
        }
        let total: u64 = jobs.iter().map(|j| j.size.unwrap_or(0)).sum::<u64>().max(jobs.len() as u64);
        let done = Arc::new(AtomicU64::new(0));
        let next = Arc::new(AtomicUsize::new(0));
        let failed = Arc::new(AtomicBool::new(false));
        let error: Arc<std::sync::Mutex<Option<anyhow::Error>>> = Arc::new(std::sync::Mutex::new(None));
        let jobs = Arc::new(jobs);
        let workers = threads.max(1).min(jobs.len());
        std::thread::scope(|scope| {
            for _ in 0..workers {
                let jobs = jobs.clone();
                let done = done.clone();
                let next = next.clone();
                let failed = failed.clone();
                let error = error.clone();
                scope.spawn(move || loop {
                    if failed.load(Ordering::Relaxed) {
                        return;
                    }
                    let i = next.fetch_add(1, Ordering::Relaxed);
                    let Some(job) = jobs.get(i) else { return };
                    let mut last = 0u64;
                    let mut mark = |d: u64, _t: u64| {
                        if d >= last {
                            done.fetch_add(d - last, Ordering::Relaxed);
                            last = d;
                        }
                    };
                    let r = self.download(&job.url, &job.dest, job.sha1.as_deref(), job.size, &mut mark);
                    if let Err(e) = r {
                        failed.store(true, Ordering::Relaxed);
                        let mut slot = error.lock().unwrap();
                        if slot.is_none() {
                            *slot = Some(e);
                        }
                        return;
                    }
                    done.fetch_add(1, Ordering::Relaxed);
                });
            }
            loop {
                if failed.load(Ordering::Relaxed) {
                    break;
                }
                let finished = next.load(Ordering::Relaxed) >= jobs.len();
                let d = done.load(Ordering::Relaxed);
                progress(d, total.max(d));
                if finished {
                    break;
                }
                std::thread::sleep(Duration::from_millis(250));
            }
        });
        if let Some(e) = error.lock().unwrap().take() {
            return Err(e);
        }
        let d = done.load(Ordering::Relaxed);
        progress(d, total.max(d));
        Ok(())
    }
}
