//! `lekha-cli`: developer and diagnostic commands.
//!
//! Phase 0 provides `eval`. `record`, `bench`, `reindex` and `import-pack` come
//! with the phases that build them.

mod eval;

use anyhow::Result;
use clap::{Parser, Subcommand};

#[derive(Parser)]
#[command(version, about = "Lekha command line")]
struct Cli {
    #[command(subcommand)]
    command: Command,
}

#[derive(Subcommand)]
enum Command {
    /// Word and character error rates over private clips, per engine and device.
    Eval(eval::Args),
}

fn main() -> Result<()> {
    match Cli::parse().command {
        Command::Eval(args) => eval::run(&args),
    }
}
