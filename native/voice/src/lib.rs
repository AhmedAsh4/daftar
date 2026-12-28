//! Speech to text with TinyASR for engine.cpp. One call loads the model, writes down one recording and lets the model
//! go again, the way engine.cpp runs whisper.cpp.

use std::ffi::{CStr, c_char};

/// Writes what is said in `samples` (`count` of them, mono, 16 kHz, from -1 to 1) into `out` as UTF-8 with a NUL at
/// the end, at most `out_len` bytes with the NUL. `model` is the recognizer (.tzf) and `vad` Silero VAD (.onnx), both
/// unzipped paths. `language` is a code the model has, such as "ar"; any other, such as "auto", means its first one.
/// Returns how many bytes of text were written (0 when nothing was said), or -1 when it failed.
///
/// # Safety
/// The strings are NUL-terminated, `samples` holds `count` floats and `out` has room for `out_len` bytes.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn daftar_voice_transcribe(
    model: *const c_char,
    vad: *const c_char,
    language: *const c_char,
    samples: *const f32,
    count: usize,
    threads: u32,
    out: *mut u8,
    out_len: usize,
) -> i64 {
    if model.is_null() || vad.is_null() || language.is_null() || samples.is_null() || out.is_null() || out_len == 0 {
        return -1;
    }
    // SAFETY: as the caller promises.
    let (model, vad, language, samples, out) = unsafe {
        (
            CStr::from_ptr(model).to_string_lossy(),
            CStr::from_ptr(vad).to_string_lossy(),
            CStr::from_ptr(language).to_string_lossy(),
            std::slice::from_raw_parts(samples, count),
            std::slice::from_raw_parts_mut(out, out_len),
        )
    };
    let Some(text) = transcribe(&model, &vad, &language, samples, threads) else { return -1 };
    // Cut at a character boundary, so the text stays valid UTF-8.
    let mut end = text.len().min(out_len - 1);
    while !text.is_char_boundary(end) {
        end -= 1;
    }
    out[..end].copy_from_slice(&text.as_bytes()[..end]);
    out[end] = 0;
    end as i64
}

fn transcribe(model: &str, vad: &str, language: &str, samples: &[f32], threads: u32) -> Option<String> {
    let mut models = tinyasr::Models::load_file(model, vad).ok()?;
    models.set_threads(threads.max(1) as usize);
    let language = if models.langs().iter().any(|code| code.eq_ignore_ascii_case(language)) {
        language.to_string()
    } else {
        models.langs().first()?.to_string()
    };
    let mut transcription = tinyasr::Transcription::new(&models, &language, tinyasr::DEFAULT_BEAM).ok()?;
    transcription.push(samples);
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
    Some(text)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn refuses_missing_files_without_crashing() {
        let mut out = [0u8; 16];
        let samples = [0.0f32; 1600];
        let result = unsafe {
            daftar_voice_transcribe(c"/no/model".as_ptr(), c"/no/vad".as_ptr(), c"ar".as_ptr(), samples.as_ptr(), samples.len(), 1, out.as_mut_ptr(), out.len())
        };
        assert_eq!(result, -1);
    }
}
