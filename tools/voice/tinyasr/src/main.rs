//! Prints what a TinyASR model hears in a 16 kHz mono 16-bit WAV file, the way bench.py runs whisper-cli.
//!
//!     daftar-tinyasr MODEL.tzf VAD.onnx LANG CLIP.wav [THREADS] [BEAM]
//!     daftar-tinyasr MODEL.tzf VAD.onnx --langs
//!     daftar-tinyasr --detect TINYLID.bin VAD.onnx CANDIDATES CLIP.wav [THREADS]
//!
//! MODEL, TINYLID and VAD are the files from TinyASR's models/ folder, unzipped. --detect prints which of the
//! comma-separated CANDIDATES (such as "ar,en") is spoken and how sure the detector is, from 0 to 1.

use std::process::ExitCode;

fn main() -> ExitCode {
    match run(std::env::args().skip(1).collect()) {
        Ok(()) => ExitCode::SUCCESS,
        Err(error) => {
            eprintln!("daftar-tinyasr: {error}");
            ExitCode::FAILURE
        }
    }
}

fn run(args: Vec<String>) -> Result<(), String> {
    if args.first().map(String::as_str) == Some("--detect") {
        return detect(&args[1..]);
    }
    let [model, vad, rest @ ..] = args.as_slice() else {
        return Err("usage: daftar-tinyasr MODEL.tzf VAD.onnx LANG CLIP.wav [THREADS] [BEAM]".into());
    };
    let mut models = tinyasr::Models::load_file(model, vad).map_err(String::from)?;
    if rest.first().map(String::as_str) == Some("--langs") {
        println!("{}", models.langs().join(" "));
        return Ok(());
    }
    let [lang, clip, more @ ..] = rest else {
        return Err("give the language and the recording".into());
    };
    let number = |at: usize, default: usize| more.get(at).map_or(Ok(default), |n| n.parse().map_err(|_| format!("not a number: {n}")));
    models.set_threads(number(0, 1)?);
    let samples = read_wav(clip)?;
    let mut transcription = tinyasr::Transcription::new(&models, lang, number(1, tinyasr::DEFAULT_BEAM)?)?;
    transcription.push(&samples);
    transcription.finish();
    let mut text = String::new();
    for piece in transcription.by_ref() {
        for word in piece {
            if !text.is_empty() && !word.join {
                text.push(' ');
            }
            text.push_str(&word.text);
        }
    }
    println!("{text}");
    Ok(())
}

/// Which candidate language is spoken in the clip, the way the app would choose a model: "ar 0.97".
fn detect(args: &[String]) -> Result<(), String> {
    let [lid, vad, candidates, clip, more @ ..] = args else {
        return Err("usage: daftar-tinyasr --detect TINYLID.bin VAD.onnx CANDIDATES CLIP.wav [THREADS]".into());
    };
    let mut model = tinyasr::lid::Model::from_file(lid).map_err(String::from)?;
    let vad = std::fs::read(vad).map_err(|e| format!("{vad}: {e}"))?;
    model.set_vad(&vad).map_err(String::from)?;
    let threads = more.first().map_or(Ok(1), |n| n.parse().map_err(|_| format!("not a number: {n}")))?;
    model.set_threads(threads);
    let samples = read_wav(clip)?;
    let candidates: Vec<&str> = candidates.split(',').map(str::trim).filter(|c| !c.is_empty()).collect();
    match model.detect(&samples, &candidates) {
        Some((lang, p)) => println!("{lang} {p:.3}"),
        None => println!("none 0"),
    }
    Ok(())
}

/// The samples of a 16 kHz mono 16-bit PCM WAV file, from -1 to 1. bench.py makes every clip this way with ffmpeg.
fn read_wav(path: &str) -> Result<Vec<f32>, String> {
    let bytes = std::fs::read(path).map_err(|e| format!("{path}: {e}"))?;
    if bytes.len() < 12 || &bytes[0..4] != b"RIFF" || &bytes[8..12] != b"WAVE" {
        return Err(format!("{path}: not a WAV file"));
    }
    let (mut at, mut format) = (12, None);
    while at + 8 <= bytes.len() {
        let id = &bytes[at..at + 4];
        let size = u32::from_le_bytes(bytes[at + 4..at + 8].try_into().unwrap()) as usize;
        let body = &bytes[at + 8..(at + 8 + size).min(bytes.len())];
        match id {
            b"fmt " if body.len() >= 16 => {
                let tag = u16::from_le_bytes([body[0], body[1]]);
                let channels = u16::from_le_bytes([body[2], body[3]]);
                let rate = u32::from_le_bytes(body[4..8].try_into().unwrap());
                let bits = u16::from_le_bytes([body[14], body[15]]);
                format = Some((tag, channels, rate, bits));
            }
            b"data" => {
                if format != Some((1, 1, tinyasr::SAMPLE_RATE, 16)) {
                    return Err(format!("{path}: needs 16 kHz mono 16-bit PCM, found (format, channels, rate, bits) {format:?}"));
                }
                return Ok(body.chunks_exact(2).map(|s| i16::from_le_bytes([s[0], s[1]]) as f32 / 32768.0).collect());
            }
            _ => {}
        }
        at += 8 + size + size % 2;
    }
    Err(format!("{path}: no audio in the file"))
}
