use anyhow::{bail, Result};
use md5::{Digest, Md5};
use serde::{Deserialize, Serialize};

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct Account {
    pub name: String,
    pub uuid: String,
    pub access_token: String,
    pub user_type: String,
}

fn offline_uuid(name: &str) -> String {
    let mut hasher = Md5::new();
    hasher.update(b"OfflinePlayer:");
    hasher.update(name.as_bytes());
    let mut h = hasher.finalize();
    h[6] = (h[6] & 0x0f) | 0x30;
    h[8] = (h[8] & 0x3f) | 0x80;
    let hex = crate::util::hex(&h);
    format!("{}-{}-{}-{}-{}", &hex[0..8], &hex[8..12], &hex[12..16], &hex[16..20], &hex[20..32])
}

impl Account {
    pub fn offline(name: &str) -> Result<Self> {
        let name = name.trim();
        if name.len() < 3 || name.len() > 16 {
            bail!("nickname must be 3-16 characters");
        }
        if !name.chars().all(|c| c.is_ascii_alphanumeric() || c == '_') {
            bail!("nickname may contain only letters, digits and underscore");
        }
        Ok(Self {
            name: name.to_string(),
            uuid: offline_uuid(name),
            access_token: "0".to_string(),
            user_type: "legacy".to_string(),
        })
    }

    pub fn from_json(raw: &str) -> Result<Self> {
        let acc: Account = serde_json::from_str(raw)?;
        if acc.name.trim().is_empty() {
            bail!("empty account name");
        }
        Ok(acc)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn offline_uuid_matches_java() {
        assert_eq!(offline_uuid("Notch"), "b50ad385-829d-3141-a216-7e7d7539ba7f");
    }

    #[test]
    fn rejects_bad_names() {
        assert!(Account::offline("ab").is_err());
        assert!(Account::offline("bad name").is_err());
        assert!(Account::offline("Good_Name").is_ok());
    }
}
