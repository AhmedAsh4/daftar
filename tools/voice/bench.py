"""Compares speech models on Egyptian Arabic, English and the two mixed, for voice entry.

    python bench.py convert                 # turn the candidate models into whisper.cpp files
    python bench.py convert --local base=FOLDER   # and a model already on disk, from its folder
    python bench.py tinyasr                 # get TinyASR's Arabic and English models and build its runner
    python bench.py run CLIPS [MODEL ...]   # score each model on your own recordings

The app runs whisper.cpp models (ggml-*.bin). The Egyptian fine-tunes on Hugging Face are only published as
Transformers weights, so `convert` downloads each one, converts it with whisper.cpp's own script and
quantises it to q5_1, the same size and kind as the model the app recommends today.

TinyASR (Telegram's, GPL-3.0-or-later) is not a Whisper model. `tinyasr` fetches only its source, its Arabic and
English models and its language detector (about 69 MB) at a fixed commit, then builds tools/voice/tinyasr, a small
runner, with cargo. The Arabic model knows standard Arabic and dialects, Egyptian among them, so `run` scores it as
"ar" and as "ar-EG". A TinyASR model recognizes one language only, so the English one is scored as "en", in place
of Whisper's "auto".

With both models and the detector there, `run` also tries what the app would do: the detector picks Arabic or
English for each clip, English only when it is at least this sure, and everything else goes to the Arabic model.
It prints what the detector said for every clip, and a "routed" row for each cut-off, so you can pick one.

CLIPS is a folder of recordings with one line of text each, in CLIPS/phrases.tsv: file name, tab, what was said.
Where more than one spelling is right for the app, list them with " | ": "دفعت 50 جنيه cash | دفعت 50 جنيه كاش".
The best match counts, so a model is not marked down for writing "كاش" where you wrote "cash".
Before scoring, both sides lose marks, punctuation and sounds in brackets, and numbers in words become digits,
so "خمسين" matches "50" and "twelve hundred" matches "1200".
phrases.tsv beside this script has phrases to read out: copy it into CLIPS and name each recording by its
number (01.m4a, 02.mp3, ...). Recording only some of them is fine. Record them on the phone, in a normal room, as you would
talk to the app. Your recordings are your voice, so keep them out of the repository (private/ is a good place).
Any format ffmpeg reads works; clips are turned into 16 kHz mono WAV before scoring.

`run` prints, for each model and language setting: word and character error rate, how long one clip took on
average, and the file size. Lower is better for all four. It also writes every transcript to CLIPS/results.tsv,
so you can see what each model actually wrote.

Needs: Python 3.10+, git, cmake, a C++ compiler, ffmpeg. `convert` also needs: pip install torch transformers
huggingface_hub numpy. `tinyasr` also needs Rust 1.85 or newer (rustup.rs).
"""
import argparse, csv, glob, os, re, shutil, statistics, subprocess, sys, time, unicodedata
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
HERE = Path(__file__).resolve().parent
WHISPER_CPP = ROOT / "native" / "whisper.cpp"
WORK = ROOT / "private" / "voice"
# Plain whisper small, which every candidate starts from. Downloaded as is, not converted.
BASELINE = ("ggml-small-q5_1.bin",
            "https://huggingface.co/ggerganov/whisper.cpp/resolve/5359861c739e955e79d9a303bcbc70fb988958b1/ggml-small-q5_1.bin")
# The candidates from issue #1. All are fine-tunes of openai/whisper-small. MAdel121/whisper-small-egyptian-arabic
# was one too, but its model.safetensors is byte for byte openai/whisper-small's (same SHA256, 1d773488...),
# so it scored exactly like plain small.
CANDIDATES = {
    "code-switched": "IbrahimAmin/code-switched-egyptian-arabic-whisper-small",
    "egyptian-hamdi": "itshamdi404/Egy_Arabic_whisper-small",
}
# "auto" is what the app uses when its language is English, "ar" when it is Arabic.
LANGUAGES = ["ar", "auto"]
# TinyASR at a fixed commit of https://github.com/dkaraush/tinyasr, and the only files the runner needs from it.
TINYASR_REPO = "https://github.com/dkaraush/tinyasr.git"
TINYASR_COMMIT = "39021c5372df3d311c9968583c60331e03ab097b"
TINYASR_FILES = ["/src/", "/include/", "/Cargo.toml", "/LICENSE", "/models/ar.tzf.gz", "/models/en-ru-uk.tzf.gz",
                 "/models/tinylid.bin.gz", "/models/silero_vad.onnx.gz"]
TINYASR_SOURCE = WORK / "tinyasr-src"  # tools/voice/tinyasr/Cargo.toml points here
TINYASR_VAD = WORK / "silero_vad.onnx"
TINYASR_LID = WORK / "tinylid.bin"
# Unzipped from models/: the Arabic model, the English one (it also has Russian and Ukrainian, which go unused),
# the language detector and the speech detector both need.
TINYASR_UNZIP = {"ar.tzf.gz": "tinyasr-ar.tzf", "en-ru-uk.tzf.gz": "tinyasr-en.tzf",
                 "tinylid.bin.gz": TINYASR_LID.name, "silero_vad.onnx.gz": TINYASR_VAD.name}
# TinyASR has no "auto". Its Arabic model has "ar" and the dialects, "ar-EG" being Egyptian; its English model
# stands in for Whisper's "auto".
TINYASR_LANGUAGES = {"ar": ["ar", "ar-EG"], "auto": ["en"]}
# How sure the detector must be that a clip is English before it goes to the English model.
CUTOFFS = [0.5, 0.6, 0.7, 0.8, 0.9, 0.95]

MARKS = re.compile("[\u064b-\u0652\u0640\u200b-\u200f\u202a-\u202e\u2066-\u2069]")
SAME = str.maketrans("أإآىةگ٠١٢٣٤٥٦٧٨٩", "ااايهك0123456789")
NOT_WORD = re.compile(r"[^\w\s]")


NOISE = re.compile(r"\[[^\]]*\]|\([^)]*\)")  # whisper's [Music], (موسيقى) and the like
THOUSANDS = re.compile(r"(?<=\d)[,٬](?=\d{3}\b)")
# Letters stuck to digits or to the other script: "ب350", "للtaxi". Split both sides the same way.
JOINED = re.compile(r"(?<=[^\W\d_])(?=\d)|(?<=\d)(?=[^\W\d_])|(?<=[\u0600-\u06ff])(?=[a-z])|(?<=[a-z])(?=[\u0600-\u06ff])")


def spellings(table):
    return {word: value for words, value in table for word in words.split()}


# Number words, Egyptian and standard Arabic and English, already normalised (one alef, ه for ة, ي for ى).
NUMBERS = spellings([
    ("صفر zero", 0), ("واحد واحده one", 1), ("اتنين اثنين اثنان two", 2),
    ("تلاته تلات ثلاثه ثلاث three", 3), ("اربعه اربع four", 4), ("خمسه خمس five", 5),
    ("سته ست six", 6), ("سبعه سبع seven", 7), ("تمنيه تمانيه ثمانيه ثماني ثمان eight", 8),
    ("تسعه تسع nine", 9), ("عشره عشر ten", 10), ("حداشر احداشر احدعشر eleven", 11),
    ("اتناشر اثناعشر twelve", 12), ("تلتاشر thirteen", 13), ("اربعتاشر arbatashar fourteen", 14),
    ("خمستاشر fifteen", 15), ("ستاشر sixteen", 16), ("سبعتاشر seventeen", 17),
    ("تمنتاشر eighteen", 18), ("تسعتاشر nineteen", 19),
    ("عشرين عشرون twenty", 20), ("تلاتين ثلاثين ثلاثون thirty", 30), ("اربعين اربعون forty", 40),
    ("خمسين خمسون fifty", 50), ("ستين ستون sixty", 60), ("سبعين سبعون seventy", 70),
    ("تمانين ثمانين ثمانون eighty", 80), ("تسعين تسعون ninety", 90),
    ("ميه مايه مائه مئه", 100), ("ميتين مايتين مائتين مئتين مائتان", 200),
    ("تلتميه ثلاثمائه ثلاثمئه", 300), ("ربعميه اربعمائه اربعمئه", 400), ("خمسميه خمسمائه خمسمئه", 500),
    ("ستميه ستمائه ستمئه", 600), ("سبعميه سبعمائه سبعمئه", 700), ("تمنميه ثمانمائه ثمانمئه", 800),
    ("تسعميه تسعمائه تسعمئه", 900), ("الفين الفان", 2000),
])
TIMES = spellings([("hundred", 100), ("الف thousand", 1000), ("الاف تلاف", 1000), ("مليون million", 10 ** 6)])
JOINS = {"و", "and"}


def number(word):
    """The value of one number word or digits, None otherwise. "وخمسين" is "و" and "خمسين"."""
    if word.isdigit():
        return int(word)
    if word in NUMBERS:
        return NUMBERS[word]
    if word.startswith("و") and word[1:] in NUMBERS:
        return NUMBERS[word[1:]]
    return None


def fits(so_far, value):
    """Whether [value] can be the next part of a number below 1000 that is [so_far] up to now. Arabic puts the
    ones before the tens ("خمسة وعشرين"), English the other way ("twenty five")."""
    ones, tens = so_far % 10, so_far // 10 % 10
    if value < 10:
        return ones == 0
    if value == 10:
        return ones > 0 and tens == 0  # "خمسة عشر"
    if value < 20:
        return so_far % 100 == 0
    if value < 100:
        return tens == 0
    return value == 100 and 0 < so_far < 10 or so_far == 0


def numbers_as_digits(words):
    """"ميتين وخمسين" and "two hundred fifty" become "250", and "15 الف" becomes "15000", so a model is
    not marked down for writing a number in words when the phrase has it in digits, or the other way."""
    out, total, current, inside = [], 0, 0, False

    def close():
        nonlocal total, current, inside
        if inside:
            out.append(str(total + current))
        total, current, inside = 0, 0, False

    for i, word in enumerate(words):
        times = TIMES.get(word)
        value = number(word)
        if inside and word in JOINS and i + 1 < len(words) and number(words[i + 1]) is not None:
            continue
        if times and inside:
            if times == 100:
                current = (current or 1) * 100
            else:
                total, current = total + (current or 1) * times, 0
        elif times and word not in ("hundred",):
            total, inside = times, True  # "الف جنيه" on its own is 1000
        elif value is not None:
            if inside and (word.isdigit() or not fits(current % 1000, value)):
                close()  # two numbers in a row, like "50 60"
            if value == 100 and 0 < current < 10:
                current *= 100  # "تلات ميه"
            else:
                current += value
            inside = True
        else:
            close()
            out.append(word)
    close()
    return out


def normalise(text):
    """What counts as the same word: no marks, one alef, ه for ة, ي for ى, Latin digits, lower case,
    numbers as digits, and no sounds in brackets."""
    text = unicodedata.normalize("NFKC", text)
    text = MARKS.sub("", NOISE.sub(" ", text).lower()).translate(SAME)
    text = JOINED.sub(" ", THOUSANDS.sub("", text))
    return " ".join(numbers_as_digits(NOT_WORD.sub(" ", text).split()))


def distance(said, heard):
    """Edits (insert, delete, replace) between two sequences."""
    row = list(range(len(heard) + 1))
    for i, a in enumerate(said, 1):
        previous, row[0] = row[0], i
        for j, b in enumerate(heard, 1):
            previous, row[j] = row[j], min(row[j] + 1, row[j - 1] + 1, previous + (a != b))
    return row[-1]


def error_rate(said, heard, unit):
    """Edits and length for the spelling of [said] closest to what was heard."""
    return min((one_rate(spelling, heard, unit) for spelling in said.split(" | ")), key=lambda r: r[0] / r[1])


def one_rate(said, heard, unit):
    said, heard = normalise(said), normalise(heard)
    if unit == "word":
        said, heard = said.split(), heard.split()
    else:
        said, heard = said.replace(" ", ""), heard.replace(" ", "")
    return distance(said, heard), max(len(said), 1)


def run(command, **kwargs):
    print("+", " ".join(str(part) for part in command), flush=True)
    return subprocess.run([str(part) for part in command], check=True, **kwargs)


def tool(name):
    """A whisper.cpp program, built on first use."""
    build = WHISPER_CPP / "build"
    for folder in (build / "bin", build / "bin" / "Release"):
        for suffix in ("", ".exe"):
            if (folder / (name + suffix)).exists():
                return folder / (name + suffix)
    if not (WHISPER_CPP / "CMakeLists.txt").exists():
        run(["git", "-C", ROOT, "submodule", "update", "--init", "native/whisper.cpp"])
    run(["cmake", "-S", WHISPER_CPP, "-B", build, "-DCMAKE_BUILD_TYPE=Release"])
    run(["cmake", "--build", build, "--config", "Release", "-j", str(os.cpu_count() or 4)])
    return tool(name)


def download(url, path):
    import urllib.request
    if not path.exists():
        print("downloading", url, flush=True)
        part = path.with_suffix(".part")
        urllib.request.urlretrieve(url, part)
        part.rename(path)


def tokenizer_files(source):
    """whisper.cpp's converter reads vocab.json and added_tokens.json. Newer Transformers keep both inside
    tokenizer.json and tokenizer_config.json instead, so write them out from there when they are missing."""
    import json
    vocab, added = source / "vocab.json", source / "added_tokens.json"
    fast = source / "tokenizer.json"
    fast = json.loads(fast.read_text(encoding="utf-8")) if fast.exists() else {}
    if not vocab.exists():
        if not fast.get("model", {}).get("vocab"):
            sys.exit(f"{source} has neither vocab.json nor a vocabulary in tokenizer.json")
        vocab.write_text(json.dumps(fast["model"]["vocab"], ensure_ascii=False), encoding="utf-8")
    if not added.exists():
        tokens = {token["content"]: token["id"] for token in fast.get("added_tokens", [])}
        config = source / "tokenizer_config.json"
        if not tokens and config.exists():
            decoder = json.loads(config.read_text(encoding="utf-8")).get("added_tokens_decoder", {})
            tokens = {token["content"]: int(id) for id, token in decoder.items()}
        added.write_text(json.dumps(tokens, ensure_ascii=False), encoding="utf-8")


def local_model(folder):
    """A model already on disk, as a Transformers folder or a Hugging Face cache folder (models--org--name),
    copied into WORK so the converter's extra files never land in someone else's cache."""
    folder = Path(folder)
    snapshots = folder / "snapshots"
    if snapshots.is_dir():
        found = [s for s in snapshots.iterdir() if (s / "config.json").exists()]
        if not found:
            sys.exit(f"no model in {snapshots}")
        folder = max(found, key=lambda s: s.stat().st_mtime)
    if not (folder / "config.json").exists():
        sys.exit(f"{folder} is not a Transformers model folder")
    return folder


def convert(args):
    from huggingface_hub import snapshot_download
    WORK.mkdir(parents=True, exist_ok=True)
    download(BASELINE[1], WORK / BASELINE[0])
    # The converter reads the mel filters from OpenAI's own whisper repository.
    openai = WORK / "openai-whisper"
    if not openai.exists():
        run(["git", "clone", "--depth", "1", "https://github.com/openai/whisper", openai])
    quantize = tool("whisper-quantize") if (WHISPER_CPP / "build").exists() else None
    local = dict(entry.split("=", 1) for entry in args.local)
    failed = []
    for name, repo in {**CANDIDATES, **local}.items():
        out = WORK / f"ggml-{name}-q5_1.bin"
        if out.exists():
            continue
        try:
            if name in local:
                source = WORK / "hf" / name
                shutil.copytree(local_model(repo), source, dirs_exist_ok=True)
            else:
                # Only what the converter reads: the weights in one format, and the settings and tokenizer.
                # Files already downloaded are kept, so running convert again downloads only what is missing.
                folder = WORK / "hf" / name
                source = Path(snapshot_download(repo, local_dir=folder, allow_patterns=["*.json", "*.txt", "*.safetensors"]))
                if not list(source.glob("*.safetensors")):
                    snapshot_download(repo, local_dir=folder, allow_patterns=["pytorch_model*.bin"])
            tokenizer_files(source)
            full = WORK / name
            full.mkdir(exist_ok=True)
            run([sys.executable, WHISPER_CPP / "models" / "convert-h5-to-ggml.py", source, openai, full])
            quantize = quantize or tool("whisper-quantize")
            run([quantize, full / "ggml-model.bin", out, "q5_1"])
            print("wrote", out, flush=True)
        except (Exception, SystemExit) as error:
            # One model failing should not stop the others.
            failed.append(name)
            print(f"\ncould not convert {name}: {error}\n", file=sys.stderr, flush=True)
    if failed:
        sys.exit(f"could not convert {', '.join(failed)}; the lines above each name say why")


def tinyasr(_args):
    """Fetches TinyASR's source, Arabic and English models and detector without the other 36 language models (the
    full repository is 1.3 GB), unzips them into WORK and builds the runner. Files already there are kept."""
    import gzip
    WORK.mkdir(parents=True, exist_ok=True)
    source = TINYASR_SOURCE
    if not (source / ".git").exists():
        run(["git", "init", "-q", source])
        run(["git", "-C", source, "remote", "add", "origin", TINYASR_REPO])
    run(["git", "-C", source, "sparse-checkout", "set", "--no-cone", *TINYASR_FILES])
    run(["git", "-C", source, "fetch", "-q", "--depth", "1", "--filter=blob:none", "origin", TINYASR_COMMIT])
    run(["git", "-C", source, "checkout", "-q", "--force", TINYASR_COMMIT])
    for packed, out in ((source / "models" / name, WORK / unzipped) for name, unzipped in TINYASR_UNZIP.items()):
        if not out.exists():
            with gzip.open(packed, "rb") as inside, open(out.with_suffix(".part"), "wb") as file:
                shutil.copyfileobj(inside, file)
            out.with_suffix(".part").rename(out)
    if shutil.which("cargo") is None:
        sys.exit("cargo not found: install Rust from https://rustup.rs, open a new terminal and run this again")
    run(["cargo", "build", "--release", "--manifest-path", HERE / "tinyasr" / "Cargo.toml", "--target-dir", WORK / "tinyasr-build"])
    print("ready:", tinyasr_runner(), *(WORK / name for name in TINYASR_UNZIP.values()), flush=True)


def tinyasr_runner():
    folder = WORK / "tinyasr-build" / "release"
    for name in ("daftar-tinyasr.exe", "daftar-tinyasr"):
        if (folder / name).exists():
            return folder / name
    sys.exit("TinyASR's runner is not built: run `python bench.py tinyasr` first")


def find(clips, name):
    """The recording called [name], with or without its extension: "01" finds 01.m4a."""
    if (clips / name).is_file():
        return clips / name
    return next((clip for clip in sorted(clips.glob(glob.escape(name) + ".*")) if clip.suffix not in (".tsv", ".txt")), None)


def wav(clip, folder):
    """The clip as 16 kHz mono WAV, which is what the app records."""
    out = folder / (clip.stem + ".wav")
    if not out.exists():
        run(["ffmpeg", "-loglevel", "error", "-y", "-i", clip, "-ar", "16000", "-ac", "1", "-c:a", "pcm_s16le", out])
    return out


def transcribe(cli, model, clip, language):
    threads = str(min(4, os.cpu_count() or 4))  # about what a phone has
    if model.suffix == ".tzf":
        command = [tinyasr_runner(), model, TINYASR_VAD, language, clip, threads]
    else:
        command = [cli, "-m", model, "-f", clip, "-l", language, "-t", threads, "-nt", "-np"]
    started = time.perf_counter()
    result = run(command, capture_output=True, text=True, encoding="utf-8")
    return " ".join(result.stdout.split()), time.perf_counter() - started


def detect(clip):
    """What the detector says of a clip, as the chance that it is English (0 to 1), and how long it took."""
    threads = str(min(4, os.cpu_count() or 4))
    started = time.perf_counter()
    said = run([tinyasr_runner(), "--detect", TINYASR_LID, TINYASR_VAD, "ar,en", clip, threads],
               capture_output=True, text=True, encoding="utf-8").stdout.split()
    took = time.perf_counter() - started
    lang, p = (said + ["none", "0"])[:2]
    return (float(p) if lang == "en" else 1 - float(p) if lang == "ar" else 0.0), took


def routed(phrases, audio, results, arabic, english):
    """Scores what the app would do: each clip to the English model when the detector is at least `cutoff` sure it
    is English, to the Arabic model otherwise. Returns table rows and transcript rows."""
    english_chance = {}
    print(f"\n{'clip':6} {'English?':>9}  phrase")
    for name, said in phrases:
        chance, took = detect(audio[name])
        english_chance[name] = (chance, took)
        print(f"{name:6} {chance:9.0%}  {said.split(' | ')[0][:60]}")
    print("Clips you said in English should be high and the rest low; the cut-off goes between them.", flush=True)
    table, rows = [], []
    for cutoff in CUTOFFS:
        words = letters = total_words = total_letters = 0
        seconds = []
        for name, said in phrases:
            chance, took = english_chance[name]
            model, language = english if chance >= cutoff else arabic
            heard, model_took = results[(model, language, name)]
            edits, size = error_rate(said, heard, "word")
            words, total_words = words + edits, total_words + size
            edits, size = error_rate(said, heard, "letter")
            letters, total_letters = letters + edits, total_letters + size
            seconds.append(took + model_took)
            rows.append([f"routed {cutoff:.0%}", language, name, said, heard])
        table.append((f"tinyasr routed, English at {cutoff:.0%}+", "ar/en", words / total_words,
                      letters / total_letters, statistics.mean(seconds), None))
    return table, rows


def score(args):
    clips = Path(args.clips)
    with open(clips / "phrases.tsv", encoding="utf-8") as file:
        phrases = [row for row in csv.reader(file, delimiter="\t") if row and not row[0].startswith("#")]
    found = {name: find(clips, name) for name, _ in phrases}
    # Recording only some of the phrases is fine: the ones without a clip are left out of the scores.
    missing = [name for name, clip in found.items() if clip is None]
    phrases = [(name, said) for name, said in phrases if found[name] is not None]
    found = {name: clip for name, clip in found.items() if clip is not None}
    if not phrases:
        sys.exit(f"no recordings found in {clips}: name them by their number, like 01.mp3")
    if missing:
        print(f"no recording for {', '.join(missing)}, so scoring {len(phrases)} clips", flush=True)
    models = [Path(m) for m in args.models] or sorted(WORK.glob("ggml-*.bin")) + sorted(WORK.glob("tinyasr-*.tzf"))
    if not models:
        sys.exit("no models: run `python bench.py convert` or `python bench.py tinyasr` first, or name the model files")
    cli = tool("whisper-cli") if any(model.suffix != ".tzf" for model in models) else None
    converted = clips / "wav"
    converted.mkdir(exist_ok=True)
    audio = {name: wav(clip, converted) for name, clip in found.items()}
    rows, table, results = [], [], {}
    for model in models:
        languages = args.languages
        if model.suffix == ".tzf":
            # Only the languages this model has, so "--languages ar en" runs each TinyASR model in its own.
            has = run([tinyasr_runner(), model, TINYASR_VAD, "--langs"], capture_output=True, text=True).stdout.split()
            wanted = dict.fromkeys(code for language in languages for code in TINYASR_LANGUAGES.get(language, [language]))
            languages = [code for code in wanted if code in has]
            if not languages:
                print(f"{model.name} has none of {', '.join(wanted) or 'these languages'}; it has {', '.join(has)}", flush=True)
        for language in languages:
            words = letters = total_words = total_letters = 0
            seconds = []
            for name, said in phrases:
                heard, took = transcribe(cli, model, audio[name], language)
                edits, size = error_rate(said, heard, "word")
                words, total_words = words + edits, total_words + size
                edits, size = error_rate(said, heard, "letter")
                letters, total_letters = letters + edits, total_letters + size
                seconds.append(took)
                rows.append([model.name, language, name, said, heard])
                results[(model.name, language, name)] = (heard, took)
            table.append((model.name, language, words / total_words, letters / total_letters,
                          statistics.mean(seconds), model.stat().st_size / 1e6))
    arabic, english = ("tinyasr-ar.tzf", "ar"), ("tinyasr-en.tzf", "en")
    if TINYASR_LID.exists() and all((*pair, name) in results for pair in (arabic, english) for name, _ in phrases):
        routed_table, routed_rows = routed(phrases, audio, results, arabic, english)
        table += routed_table
        rows += routed_rows
    # Two models that write the same thing for every clip are most likely the same weights.
    heard = {}
    for model, language, _, _, text in rows:
        if not model.startswith("routed"):  # routed rows repeat the models they route to
            heard.setdefault((model, language), []).append(text)
    seen = {}
    for (model, language), texts in heard.items():
        twin = seen.setdefault((language, tuple(texts)), model)
        if twin != model:
            print(f"{model} wrote exactly what {twin} wrote for every clip ({language}), so it is most likely the same model", flush=True)
    with open(clips / "results.tsv", "w", encoding="utf-8", newline="") as file:
        writer = csv.writer(file, delimiter="\t")
        writer.writerow(["model", "language", "clip", "said", "heard"])
        writer.writerows(rows)
    print(f"\n{'model':40} {'lang':5} {'WER':>6} {'CER':>6} {'sec/clip':>9} {'MB':>5}")
    for name, language, wer, cer, took, size in sorted(table, key=lambda row: row[2]):
        size = "" if size is None else f"{size:5.0f}"  # routed rows use two models and the detector
        print(f"{name:40} {language:5} {wer:6.1%} {cer:6.1%} {took:9.2f} {size:>5}")
    if any(row[1] == "ar/en" for row in table):
        print(f"\nRouted rows use the Arabic and English models and the detector, "
              f"{sum((WORK / name).stat().st_size for name in TINYASR_UNZIP.values()) / 1e6:.0f} MB in all.")
    print(f"\nEvery transcript is in {clips / 'results.tsv'}")


def main():
    # Windows consoles are not UTF-8 by default, and transcripts are Arabic.
    for stream in (sys.stdout, sys.stderr):
        if hasattr(stream, "reconfigure"):
            stream.reconfigure(encoding="utf-8", errors="replace")
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    commands = parser.add_subparsers(dest="command", required=True)
    converting = commands.add_parser("convert", help="download and convert the candidate models")
    converting.add_argument("--local", nargs="*", default=[], metavar="NAME=FOLDER",
                            help="also convert models already on disk, such as base=F:\\models\\models--openai--whisper-base")
    converting.set_defaults(go=convert)
    commands.add_parser("tinyasr", help="get TinyASR's Arabic model and build its runner").set_defaults(go=tinyasr)
    scoring = commands.add_parser("run", help="score models on your recordings")
    scoring.add_argument("clips", help="folder with the recordings and phrases.tsv")
    scoring.add_argument("models", nargs="*", help="ggml .bin or TinyASR .tzf files; default: everything `convert` and `tinyasr` made")
    scoring.add_argument("--languages", nargs="+", default=LANGUAGES, help="whisper language settings to try")
    scoring.set_defaults(go=score)
    args = parser.parse_args()
    args.go(args)


if __name__ == "__main__":
    main()
