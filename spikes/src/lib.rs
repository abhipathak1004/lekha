//! Shared plumbing for the Phase 0 spikes: arguments, results and isolation.
//!
//! Every model and device combination runs in its own child process. A driver
//! crash then loses one row rather than the whole run, and the peak memory
//! figure belongs to that combination alone.

use std::path::{Path, PathBuf};
use std::process::{Command, Stdio};

use anyhow::{Context, Result};
use serde::{Deserialize, Serialize};

const RESULT_PREFIX: &str = "SPIKE-RESULT ";

/// One row of `spike-results/<name>.json`. It never holds transcript text.
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct RunResult {
    pub device: String,
    pub model: String,
    pub precision: String,
    pub audio_s: f64,
    /// Load and compile time with an empty cache.
    pub load_first_s: Option<f64>,
    /// Load time again, with the compile cache filled.
    pub load_cached_s: Option<f64>,
    pub wall_s: Option<f64>,
    /// Wall time divided by audio time. Below 1 is faster than real time.
    pub rtf: Option<f64>,
    /// Peak resident memory of the process. Memory held by the GPU or NPU driver
    /// may not be counted.
    pub peak_rss_mb: Option<f64>,
    /// Spike-specific details.
    pub notes: Vec<String>,
    pub error: Option<String>,
}

/// The folder holding the executable: where the zip keeps models and results.
pub fn home_dir() -> PathBuf {
    std::env::current_exe()
        .ok()
        .and_then(|exe| exe.parent().map(Path::to_path_buf))
        .unwrap_or_else(|| PathBuf::from("."))
}

/// A guess at the precision from the model folder name.
pub fn precision_of(model: &str) -> String {
    ["int4", "int8", "fp16", "fp32"]
        .into_iter()
        .find(|p| model.contains(p))
        .unwrap_or("unknown")
        .to_uppercase()
}

/// In a child process: send the result back to the parent.
pub fn emit(result: &RunResult) -> Result<()> {
    let mut result = result.clone();
    result.peak_rss_mb = peak_rss_mb();
    println!("{RESULT_PREFIX}{}", serde_json::to_string(&result)?);
    Ok(())
}

/// Run this executable again with `args` and collect the result it emits. Other
/// output is passed through.
pub fn run_isolated(args: &[String], blank: RunResult) -> RunResult {
    let output = std::env::current_exe()
        .context("locating this executable")
        .and_then(|exe| {
            Command::new(exe)
                .args(args)
                .stderr(Stdio::inherit())
                .output()
                .context("starting the child process")
        });
    let output = match output {
        Ok(output) => output,
        Err(e) => {
            return RunResult {
                error: Some(format!("{e:#}")),
                ..blank
            }
        }
    };

    let mut result = None;
    for line in String::from_utf8_lossy(&output.stdout).lines() {
        match line.strip_prefix(RESULT_PREFIX) {
            Some(json) => result = serde_json::from_str(json).ok(),
            None => println!("{line}"),
        }
    }
    result.unwrap_or_else(|| RunResult {
        error: Some(format!(
            "the process ended without a result ({}); the driver may have crashed",
            output.status
        )),
        ..blank
    })
}

/// Print a summary table and write `<out>/<name>.json`.
pub fn report<T: Serialize>(out: &Path, name: &str, value: &T) -> Result<()> {
    std::fs::create_dir_all(out).with_context(|| format!("creating {}", out.display()))?;
    let path = out.join(format!("{name}.json"));
    std::fs::write(&path, serde_json::to_string_pretty(value)?)
        .with_context(|| format!("writing {}", path.display()))?;
    println!("\nSaved {}", path.display());
    Ok(())
}

pub fn print_table(results: &[RunResult]) {
    let number = |v: Option<f64>| v.map_or_else(|| "-".to_string(), |v| format!("{v:.2}"));
    println!(
        "\n{:<8} {:<34} {:>9} {:>9} {:>7} {:>9}  status",
        "device", "model", "load s", "cached s", "RTF", "peak MB"
    );
    for r in results {
        println!(
            "{:<8} {:<34} {:>9} {:>9} {:>7} {:>9}  {}",
            r.device,
            r.model,
            number(r.load_first_s),
            number(r.load_cached_s),
            number(r.rtf),
            number(r.peak_rss_mb),
            if r.error.is_some() { "FAILED" } else { "ok" }
        );
    }
}

/// Peak resident set size of this process in MB.
#[cfg(windows)]
pub fn peak_rss_mb() -> Option<f64> {
    use windows_sys::Win32::System::ProcessStatus::{
        K32GetProcessMemoryInfo, PROCESS_MEMORY_COUNTERS,
    };
    use windows_sys::Win32::System::Threading::GetCurrentProcess;

    let size = std::mem::size_of::<PROCESS_MEMORY_COUNTERS>() as u32;
    // SAFETY: the struct is plain data, and its size is passed alongside it.
    unsafe {
        let mut counters: PROCESS_MEMORY_COUNTERS = std::mem::zeroed();
        let ok = K32GetProcessMemoryInfo(GetCurrentProcess(), &mut counters, size);
        (ok != 0).then(|| counters.PeakWorkingSetSize as f64 / 1e6)
    }
}

/// Peak resident set size of this process in MB.
#[cfg(unix)]
pub fn peak_rss_mb() -> Option<f64> {
    // SAFETY: getrusage fills the zeroed struct it is given.
    let usage = unsafe {
        let mut usage: libc::rusage = std::mem::zeroed();
        (libc::getrusage(libc::RUSAGE_SELF, &mut usage) == 0).then_some(usage)
    }?;
    // macOS reports bytes, Linux kilobytes.
    let unit = if cfg!(target_os = "macos") {
        1.0
    } else {
        1024.0
    };
    Some(usage.ru_maxrss as f64 * unit / 1e6)
}
