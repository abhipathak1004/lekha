//! OpenVINO runtime loading and device listing.
//!
//! Phase 0 scope: find the runtime and describe the devices. The NPU → GPU → CPU
//! fallback chain, compile cache policy and benchmark arrive in Phase 1.

use std::collections::BTreeMap;
use std::env::consts::{DLL_PREFIX, DLL_SUFFIX};
use std::path::{Path, PathBuf};

use anyhow::{anyhow, Context, Result};
use openvino::{Core, DeviceType, PropertyKey};
use serde::{Deserialize, Serialize};

/// Overrides where the runtime libraries are loaded from.
pub const LIB_DIR_ENV: &str = "LEKHA_OPENVINO_DIR";

fn library_file(name: &str) -> String {
    format!("{DLL_PREFIX}{name}{DLL_SUFFIX}")
}

/// The directory of a bundled runtime: `LEKHA_OPENVINO_DIR`, else the folder of
/// the running executable, if either holds the OpenVINO C library.
fn bundled_dir() -> Option<PathBuf> {
    let from_env = std::env::var_os(LIB_DIR_ENV).map(PathBuf::from);
    let beside_exe = std::env::current_exe()
        .ok()
        .and_then(|exe| exe.parent().map(Path::to_path_buf));
    [from_env, beside_exe]
        .into_iter()
        .flatten()
        .find(|dir| dir.join(library_file("openvino_c")).is_file())
}

fn prepend_to_search_path(dir: &Path) {
    if !cfg!(windows) {
        return;
    }
    let current = std::env::var_os("PATH").unwrap_or_default();
    let paths = std::iter::once(dir.to_path_buf()).chain(std::env::split_paths(&current));
    if let Ok(joined) = std::env::join_paths(paths) {
        std::env::set_var("PATH", joined);
    }
}

/// Load the OpenVINO runtime. Call once at start-up, before spawning threads.
///
/// Without a bundled runtime this falls back to the usual OpenVINO environment
/// variables (`OPENVINO_INSTALL_DIR`, `INTEL_OPENVINO_DIR`, `PATH`).
pub fn init_runtime() -> Result<()> {
    match bundled_dir() {
        Some(dir) => {
            prepend_to_search_path(&dir);
            let path = dir.join(library_file("openvino_c"));
            openvino_sys::library::load_from(path)
        }
        None => openvino_sys::library::load(),
    }
    .map_err(|e| anyhow!("could not load the OpenVINO runtime: {e}"))
}

/// Load the OpenVINO GenAI library (needed for Whisper only).
pub fn init_genai() -> Result<()> {
    init_runtime()?;
    let bundled = bundled_dir()
        .map(|dir| dir.join(library_file("openvino_genai_c")))
        .filter(|path| path.is_file());
    match bundled {
        Some(path) => openvino_genai::load_from(path),
        None => openvino_genai::load(),
    }
    .map_err(|e| anyhow!("could not load the OpenVINO GenAI runtime: {e}"))
}

/// Whether device properties (such as `CACHE_DIR`) can be passed to the runtime.
///
/// The Rust bindings call OpenVINO's variadic C functions through fixed
/// signatures. That works on Windows x64 but not on Apple Silicon, where
/// variadic arguments are passed differently, so Mac development runs without
/// device properties.
pub const fn properties_supported() -> bool {
    !cfg!(all(target_vendor = "apple", target_arch = "aarch64"))
}

/// One OpenVINO device and what it reports about itself.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DeviceInfo {
    /// `CPU`, `GPU`, `NPU`, ...
    pub id: String,
    pub properties: BTreeMap<String, String>,
}

/// List the available devices with their names and driver or compiler versions.
pub fn list_devices(core: &Core) -> Result<Vec<DeviceInfo>> {
    let ids: Vec<String> = core
        .available_devices()
        .context("listing OpenVINO devices")?
        .iter()
        .map(ToString::to_string)
        .collect();

    Ok(ids
        .into_iter()
        .map(|id| {
            let device = DeviceType::from(id.as_str());
            let read = |key: &str| {
                let key = PropertyKey::Other(key.to_string().into());
                core.get_property(&device, &key).ok()
            };

            let mut names: Vec<String> = [
                "FULL_DEVICE_NAME",
                "DEVICE_ARCHITECTURE",
                "OPTIMIZATION_CAPABILITIES",
            ]
            .map(String::from)
            .to_vec();
            if let Some(supported) = read("SUPPORTED_PROPERTIES") {
                names.extend(
                    supported
                        .split(|c: char| !(c.is_ascii_alphanumeric() || c == '_'))
                        .filter(|n| n.contains("DRIVER") || n.contains("VERSION"))
                        .map(String::from),
                );
            }

            let properties = names
                .into_iter()
                .filter_map(|name| read(&name).map(|value| (name, value)))
                .collect();
            DeviceInfo { id, properties }
        })
        .collect())
}
