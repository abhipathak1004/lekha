//! Spike 0.4: record the microphone ("Me") and the system output loopback
//! ("Others") into two 16 kHz mono WAV files.

use std::path::PathBuf;

use clap::Parser;

#[derive(Parser)]
struct Args {
    /// How long to record.
    #[arg(long, default_value_t = 120)]
    seconds: u64,
    /// Folder for the WAV files and JSON results.
    #[arg(long)]
    out: Option<PathBuf>,
    /// Record only the microphone, to sample_60s.wav beside the exe.
    #[arg(long)]
    sample: bool,
}

#[cfg(windows)]
mod capture;

fn main() -> anyhow::Result<()> {
    let args = Args::parse();
    #[cfg(windows)]
    return capture::run(&args);
    #[cfg(not(windows))]
    {
        let _ = (args.seconds, args.out, args.sample);
        anyhow::bail!("spike-loopback needs Windows (WASAPI)")
    }
}
