//! Speech to text with TinyASR for engine.cpp. A [`Listener`] reads the model in while someone talks, and
//! writes down what they said once they are done.

use std::ffi::{CStr, c_char};
use std::mem::ManuallyDrop;

use tinyasr::{DEFAULT_BEAM, Models, Transcription, Word};

pub struct Listener {
    transcription: ManuallyDrop<Transcription<'static>>, // borrows `models`
    models: *mut Models,
}

impl Listener {
    fn open(model: &str, vad: &str, language: &str, threads: u32) -> Option<Listener> {
        let mut models = Models::load_file(model, vad).ok()?;
        models.set_threads(threads.max(1) as usize);
        let language = if models.langs().iter().any(|code| code.eq_ignore_ascii_case(language)) {
            language.to_string()
        } else {
            models.langs().first()?.to_string()
        };
        let models = Box::into_raw(Box::new(models));
        // SAFETY: `models` stays where it is until `drop` frees it, after the transcription.
        match Transcription::new(unsafe { &*models }, &language, DEFAULT_BEAM) {
            Ok(transcription) => Some(Listener { transcription: ManuallyDrop::new(transcription), models }),
            Err(_) => {
                // SAFETY: it comes from the box above, and nothing borrows it.
                drop(unsafe { Box::from_raw(models) });
                None
            }
        }
    }

    /// Only keeps the samples. TinyASR can write down a sentence as soon as it ends, but then hears less around it and
    /// often writes something else.
    fn hear(&mut self, samples: &[f32]) {
        self.transcription.push(samples);
    }

    fn finish(&mut self) -> String {
        self.transcription.finish();
        let mut said = String::new();
        for Word { text, join, .. } in self.transcription.by_ref().flatten() {
            if !said.is_empty() && !join {
                said.push(' ');
            }
            said.push_str(&text);
        }
        said
    }
}

impl Drop for Listener {
    fn drop(&mut self) {
        // SAFETY: neither is used again. `models` comes from the box in `open`, and nothing borrows it any more.
        unsafe {
            ManuallyDrop::drop(&mut self.transcription);
            drop(Box::from_raw(self.models));
        }
    }
}

/// Reads the models in, or returns null. `model` is the recognizer (.tzf) and `vad` Silero VAD (.onnx), both unzipped
/// paths. `language` is a code the model has, such as "ar"; any other, such as "auto", means its first one.
///
/// # Safety
/// The strings are NUL-terminated.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn daftar_voice_open(model: *const c_char, vad: *const c_char, language: *const c_char, threads: u32) -> *mut Listener {
    if model.is_null() || vad.is_null() || language.is_null() {
        return std::ptr::null_mut();
    }
    // SAFETY: as the caller promises.
    let [model, vad, language] = [model, vad, language].map(|text| unsafe { CStr::from_ptr(text) }.to_string_lossy());
    Listener::open(&model, &vad, &language, threads).map_or(std::ptr::null_mut(), |listener| Box::into_raw(Box::new(listener)))
}

/// Takes the next `count` samples, mono, 16 kHz, from -1 to 1.
///
/// # Safety
/// `listener` is from `daftar_voice_open`, and `samples` holds `count` floats.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn daftar_voice_hear(listener: *mut Listener, samples: *const f32, count: usize) {
    if count == 0 {
        return; // `samples` can be null then
    }
    // SAFETY: as the caller promises.
    unsafe { (*listener).hear(std::slice::from_raw_parts(samples, count)) }
}

/// Ends the recording and writes what was said into `out` as UTF-8, at most `out_len` bytes. Returns how many it wrote.
///
/// # Safety
/// `listener` is from `daftar_voice_open`, and `out` has room for `out_len` bytes.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn daftar_voice_finish(listener: *mut Listener, out: *mut u8, out_len: usize) -> usize {
    // SAFETY: as the caller promises.
    let (text, out) = unsafe { ((*listener).finish(), std::slice::from_raw_parts_mut(out, out_len)) };
    // Cut at a character boundary, so the text stays valid UTF-8.
    let mut end = text.len().min(out_len);
    while !text.is_char_boundary(end) {
        end -= 1;
    }
    out[..end].copy_from_slice(&text.as_bytes()[..end]);
    end
}

/// # Safety
/// `listener` is from `daftar_voice_open`, and is not used again.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn daftar_voice_close(listener: *mut Listener) {
    // SAFETY: as the caller promises.
    drop(unsafe { Box::from_raw(listener) });
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn refuses_missing_files_without_crashing() {
        let listener = unsafe { daftar_voice_open(c"/no/model".as_ptr(), c"/no/vad".as_ptr(), c"ar".as_ptr(), 1) };
        assert!(listener.is_null());
    }
}
