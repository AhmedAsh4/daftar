"""Compares speech models on Egyptian Arabic, English and the two mixed, for voice entry.

    python bench.py convert                 # turn the candidate models into whisper.cpp files
    python bench.py convert --local base=FOLDER   # and a model already on disk, from its folder
    python bench.py run CLIPS [MODEL ...]   # score each model on your own recordings

The app runs whisper.cpp models (ggml-*.bin). The Egyptian fine-tunes on Hugging Face are only published as
Transformers weights, so `convert` downloads each one, converts it with whisper.cpp's own script and
quantises it to q5_1, the same size and kind as the model the app recommends today.

CLIPS is a folder of recordings with one line of text each, in CLIPS/phrases.tsv: file name, tab, what was said.
Where more than one spelling is right for the app, list them with " | ": "دفعت 50 جنيه cash | دفعت 50 جنيه كاش".
The best match counts, so a model is not marked down for writing "كاش" where you wrote "cash".
phrases.tsv beside this script has phrases to read out: copy it into CLIPS and name each recording by its
number (01.m4a, 02.mp3, ...). Recording only some of them is fine. Record them on the phone, in a normal room, as you would
talk to the app. Your recordings are your voice, so keep them out of the repository (private/ is a good place).
Any format ffmpeg reads works; clips are turned into 16 kHz mono WAV before scoring.

`run` prints, for each model and language setting: word and character error rate, how long one clip took on
average, and the file size. Lower is better for all four. It also writes every transcript to CLIPS/results.tsv,
so you can see what each model actually wrote.

Needs: Python 3.10+, git, cmake, a C++ compiler, ffmpeg. `convert` also needs: pip install torch transformers
huggingface_hub numpy
"""
import argparse, csv, glob, os, re, shutil, statistics, subprocess, sys, time, unicodedata
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
HERE = Path(__file__).resolve().parent
WHISPER_CPP = ROOT / "native" / "whisper.cpp"
WORK = ROOT / "private" / "voice"
# The model the app recommends today, from online/Online.kt. Downloaded as is, not converted.
BASELINE = ("ggml-small-q5_1.bin",
            "https://huggingface.co/ggerganov/whisper.cpp/resolve/5359861c739e955e79d9a303bcbc70fb988958b1/ggml-small-q5_1.bin")
# The candidates from issue #1. All are fine-tunes of openai/whisper-small.
CANDIDATES = {
    "code-switched": "IbrahimAmin/code-switched-egyptian-arabic-whisper-small",
    "egyptian-madel": "MAdel121/whisper-small-egyptian-arabic",
    "egyptian-hamdi": "itshamdi404/Egy_Arabic_whisper-small",
}
# "auto" is what the app uses when its language is English, "ar" when it is Arabic.
LANGUAGES = ["ar", "auto"]

MARKS = re.compile("[\u064b-\u0652\u0640\u200b-\u200f\u202a-\u202e\u2066-\u2069]")
SAME = str.maketrans("أإآىةگ٠١٢٣٤٥٦٧٨٩", "ااايهك0123456789")
NOT_WORD = re.compile(r"[^\w\s]")


def normalise(text):
    """What counts as the same word: no marks, one alef, ه for ة, ي for ى, Latin digits, lower case."""
    text = unicodedata.normalize("NFKC", text)
    text = MARKS.sub("", text.lower()).translate(SAME)
    return " ".join(NOT_WORD.sub(" ", text).split())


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
    for name, repo in {**CANDIDATES, **local}.items():
        out = WORK / f"ggml-{name}-q5_1.bin"
        if out.exists():
            continue
        if name in local:
            source = WORK / "hf" / name
            shutil.copytree(local_model(repo), source, dirs_exist_ok=True)
        else:
            # Only what the converter reads: the weights in one format, and the settings and tokenizer.
            source = Path(snapshot_download(repo, local_dir=WORK / "hf" / name, allow_patterns=["*.json", "*.txt", "*.safetensors"]))
        tokenizer_files(source)
        full = WORK / name
        full.mkdir(exist_ok=True)
        run([sys.executable, WHISPER_CPP / "models" / "convert-h5-to-ggml.py", source, openai, full])
        quantize = quantize or tool("whisper-quantize")
        run([quantize, full / "ggml-model.bin", out, "q5_1"])
        print("wrote", out, flush=True)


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
    started = time.perf_counter()
    result = run([cli, "-m", model, "-f", clip, "-l", language, "-t", threads, "-nt", "-np"],
                 capture_output=True, text=True, encoding="utf-8")
    return " ".join(result.stdout.split()), time.perf_counter() - started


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
    models = [Path(m) for m in args.models] or sorted(WORK.glob("ggml-*.bin"))
    if not models:
        sys.exit("no models: run `python bench.py convert` first, or name the .bin files")
    cli = tool("whisper-cli")
    converted = clips / "wav"
    converted.mkdir(exist_ok=True)
    audio = {name: wav(clip, converted) for name, clip in found.items()}
    rows, table = [], []
    for model in models:
        for language in args.languages:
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
            table.append((model.name, language, words / total_words, letters / total_letters,
                          statistics.mean(seconds), model.stat().st_size / 1e6))
    with open(clips / "results.tsv", "w", encoding="utf-8", newline="") as file:
        writer = csv.writer(file, delimiter="\t")
        writer.writerow(["model", "language", "clip", "said", "heard"])
        writer.writerows(rows)
    print(f"\n{'model':40} {'lang':5} {'WER':>6} {'CER':>6} {'sec/clip':>9} {'MB':>5}")
    for name, language, wer, cer, took, size in sorted(table, key=lambda row: row[2]):
        print(f"{name:40} {language:5} {wer:6.1%} {cer:6.1%} {took:9.2f} {size:5.0f}")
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
    scoring = commands.add_parser("run", help="score models on your recordings")
    scoring.add_argument("clips", help="folder with the recordings and phrases.tsv")
    scoring.add_argument("models", nargs="*", help="ggml .bin files; default: everything `convert` made")
    scoring.add_argument("--languages", nargs="+", default=LANGUAGES, help="whisper language settings to try")
    scoring.set_defaults(go=score)
    args = parser.parse_args()
    args.go(args)


if __name__ == "__main__":
    main()
