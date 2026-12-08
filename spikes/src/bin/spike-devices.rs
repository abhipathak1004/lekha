//! Spike 0.1: which OpenVINO devices exist, and which drivers back them.

use std::path::PathBuf;

use anyhow::Result;
use clap::Parser;
use openvino::Core;

#[derive(Parser)]
struct Args {
    /// Folder for the JSON results.
    #[arg(long)]
    out: Option<PathBuf>,
}

fn main() -> Result<()> {
    let args = Args::parse();
    let out = args
        .out
        .unwrap_or_else(|| spikes::home_dir().join("spike-results"));

    lekha_devices::init_runtime()?;
    let core = Core::new()?;
    let version = openvino::version();
    println!("OpenVINO {}", version.build_number);

    let devices = lekha_devices::list_devices(&core)?;
    for device in &devices {
        println!("\n{}", device.id);
        for (name, value) in &device.properties {
            println!("  {name}: {value}");
        }
    }

    let missing: Vec<&str> = ["CPU", "GPU", "NPU"]
        .into_iter()
        .filter(|wanted| !devices.iter().any(|d| d.id.starts_with(wanted)))
        .collect();
    if missing.is_empty() {
        println!("\nPASS: CPU, GPU and NPU are all listed.");
    } else {
        println!("\nNOT PASSED: missing {}.", missing.join(", "));
    }

    spikes::report(
        &out,
        "devices",
        &serde_json::json!({
            "openvino": version.build_number,
            "devices": devices,
            "missing": missing,
        }),
    )
}
