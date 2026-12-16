"""Trains and tests the "did money move?" classifier that ships in app/src/main/assets.

    python train.py DATASET [--write]

DATASET has one message per line: sender, label (1 = money moved), base64 of the text, separated by tabs.
It is built from a real inbox, so it never goes in the repository. Only numpy is needed.
Features must match app/src/main/kotlin/dev/ahmedashraaff/daftar/capture/Classifier.kt exactly.
"""
import base64, collections, re, struct, sys, zlib
from pathlib import Path
import numpy as np

BUCKETS = 1 << 15
SIZES = range(2, 6)
THRESHOLD = -2  # low on purpose: a false yes costs one tap, a false no loses a payment
ROOT = Path(__file__).resolve().parents[2]
MARKS = re.compile("[ً-ْـ​-‏‪-‮⁦-⁩؜]")
CURRENCY = (r"(?:EGP|E\.G\.P\.?|L\.?E\.?|USD|EUR|GBP|SAR|AED|KWD|JOD|QAR|BHD|OMR|TRY|\$|€|£"
            r"|جنيهات|جنيها|جنيه|جنية|ج\.م|جم|ج|دولار|يورو|ريال|درهم|دينار)")
NUMBER = r"[0-9٠-٩][0-9٠-٩,٬]*(?:[.٫][0-9٠-٩]+)?"
AMOUNT = re.compile(rf"{NUMBER}\s*{CURRENCY}(?!\w)|(?<!\w){CURRENCY}\s*{NUMBER}", re.I)
INVENTED_WEIGHT = 4  # refusals and reminders are rare in one inbox, but look most like payments
INVENTED_PAYMENTS = [
    "تم خصم 125.50 جم من بطاقتك رقم 1234 عند TEST SHOP يوم 01-02",
    "Your account was debited by EGP 300.00 at TEST SHOP on 01/02",
    "تم إيداع مبلغ ١٢٠٠ جنيه في حسابك",
]
SAME = str.maketrans("أإآىة", "ااايه")


def normalise(text):
    text = MARKS.sub("", text.lower()).translate(SAME)
    text = re.sub(r"https?://\S+", " url ", text)
    text = re.sub("[0-9٠-٩]+", "0", text)
    return " " + re.sub(r"[ \t\r\n ]+", " ", text).strip(" ") + " "


def ngrams(text):
    text = normalise(text)
    return {text[i:i + n] for n in SIZES for i in range(len(text) - n + 1)}


def bucket(gram):
    """32-bit FNV-1a over UTF-16 code units, as Kotlin sees the string."""
    h = 0x811C9DC5
    units = gram.encode("utf-16-le")
    for i in range(0, len(units), 2):
        h = ((h ^ (units[i] | units[i + 1] << 8)) * 0x01000193) & 0xFFFFFFFF
    return (h ^ (h >> 15)) % BUCKETS


def load(path):
    """Messages that differ only in digits count once."""
    rows = {}
    invented = 0
    for line in open(path, encoding="utf-8"):
        sender, label, text = line.rstrip("\n").split("\t")
        text = base64.b64decode(text).decode()
        rows[normalise(text)] = (sender, int(label), text)
    for line in open(Path(__file__).with_name("hard_negatives.tsv"), encoding="utf-8"):
        if not line.startswith("#"):
            # As five senders, so that testing always holds some of them back.
            rows[normalise(line)] = (f"invented {invented % 5}", 0, line.strip())
            invented += 1
    return list(rows.values())


class Features:
    """Every n-gram of every message as numpy arrays: message, n-gram, bucket and sender."""

    def __init__(self, rows):
        ids, buckets, message, gram = {}, [], [], []
        for i, (_, _, text) in enumerate(rows):
            for g in sorted(ngrams(text)):
                if g not in ids:
                    ids[g] = len(ids)
                    buckets.append(bucket(g))
                message.append(i)
                gram.append(ids[g])
        names = {s: i for i, s in enumerate(sorted({s for s, _, _ in rows}))}
        self.message, self.gram = np.array(message), np.array(gram)
        self.bucket = np.array(buckets)[self.gram]
        self.sender = np.array([names[s] for s, _, _ in rows])[self.message]
        self.grams, self.senders = len(ids), len(names)
        self.label = np.array([l for _, l, _ in rows], float)
        self.names = [s for s, _, _ in rows]

    def shared(self, keep):
        """Only n-grams that two training senders use. Names and account fragments never reach the weights."""
        pairs = np.unique(self.gram[keep] * self.senders + self.sender[keep])
        return (np.bincount(pairs // self.senders, minlength=self.grams) > 1)[self.gram]

    def sparse(self, keep):
        """Message, bucket and value of each non-zero feature. Each message has length 1."""
        cells = np.unique(self.message[keep] * BUCKETS + self.bucket[keep])
        r, c = cells // BUCKETS, cells % BUCKETS
        return r, c, np.bincount(r, minlength=len(self.names))[r] ** -0.5


def fit(features, training, l2=1e-4, steps=120):
    """Logistic regression on the messages marked in [training]."""
    keep = training[features.message]
    r, c, v = features.sparse(keep & features.shared(keep))
    y, n = features.label, len(features.names)
    # A bank with a thousand messages must not drown one with ten.
    count = collections.Counter(zip(features.names, y))
    weight = np.array([count[key] ** -0.5 for key in zip(features.names, y)]) * training
    weight *= np.where([name.startswith("invented") for name in features.names], INVENTED_WEIGHT, 1)
    for label in (0, 1):
        weight[y == label] /= weight[y == label].sum()
    w, bias = np.zeros(BUCKETS), 0.0
    m, m2, mb, mb2 = np.zeros(BUCKETS), np.zeros(BUCKETS), 0.0, 0.0
    for t in range(1, steps + 1):  # Adam
        error = weight * (1 / (1 + np.exp(-np.bincount(r, v * w[c], n) - bias)) - y)
        g, gb = np.bincount(c, v * error[r], BUCKETS) + l2 * w, error.sum()
        m, m2 = 0.9 * m + 0.1 * g, 0.999 * m2 + 0.001 * g * g
        mb, mb2 = 0.9 * mb + 0.1 * gb, 0.999 * mb2 + 0.001 * gb * gb
        a, b = 1 - 0.9 ** t, 1 - 0.999 ** t
        w -= 0.05 * (m / a) / (np.sqrt(m2 / b) + 1e-6)
        bias -= 0.05 * (mb / a) / ((mb2 / b) ** 0.5 + 1e-6)
    return w, bias


def score(w, bias, text):
    """As shipped: every bucket takes part, and ones never trained have weight 0."""
    cols = {bucket(g) for g in ngrams(text)}
    return float(sum(w[c] for c in sorted(cols)) / max(len(cols), 1) ** 0.5 + bias)


def unseen_scores(features):
    """Scores every message with a model that never saw its sender."""
    names = np.array(features.names)
    paying = sorted(set(names[features.label == 1]))
    mine = [s for s in paying if not s.startswith("PW ")]
    public = [s for s in paying if s.startswith("PW ")]
    others = sorted(set(names) - set(paying))
    folds = [[s] for s in mine] + [public[i::10] for i in range(10)] + [others[i::6] for i in range(6)]
    r, c, v = features.sparse(np.ones(len(features.message), bool))
    out = np.zeros(len(names))
    for fold in folds:
        held_out = np.isin(names, fold)
        q, scale, bias = quantise(*fit(features, ~held_out))
        out[held_out] = (np.bincount(r, v * (q * scale)[c], len(names)) + bias)[held_out]
    return out


def quantise(w, bias):
    scale = np.abs(w).max() / 127
    return np.round(w / scale).astype(np.int8), float(np.float32(scale)), float(np.float32(bias))


def report(rows, scores):
    """Prints how unseen senders fare. Only messages with an amount are ever asked about."""
    y = np.array([label for _, label, _ in rows])
    # The public examples are all payments, many in currencies the app does not look for. Judge their wording only.
    amount = np.array([s.startswith("PW ") or bool(AMOUNT.search(t)) for s, _, t in rows])
    mine = np.array([not s.startswith("PW ") for s, _, _ in rows])
    invented = np.array([s.startswith("invented") for s, _, _ in rows])
    print(f"{len(rows)} different messages, {y.sum()} payments, {len({s for s, l, _ in rows if l})} senders with payments")
    for threshold in (THRESHOLD - 1, THRESHOLD, THRESHOLD + 1, THRESHOLD + 2):
        caught = amount & (scores > threshold)
        print(f"threshold {threshold:4}: caught {caught[y == 1].mean():.1%} (own inbox {caught[(y == 1) & mine].mean():.1%}), "
              f"false alarms {caught[y == 0].mean():.1%} (with an amount {caught[(y == 0) & amount].mean():.1%}, invented {caught[invented & amount].mean():.1%})")
    return amount & (scores > THRESHOLD)


if __name__ == "__main__":
    rows = load(sys.argv[1])
    features = Features(rows)
    scores = unseen_scores(features)
    caught = report(rows, scores)
    if "--senders" in sys.argv:  # prints sender names only
        for s in sorted({s for s, l, _ in rows if l}):
            mine = [i for i, row in enumerate(rows) if row[0] == s and row[1]]
            print(f"  {s}: {caught[mine].sum()}/{len(mine)} lowest {scores[mine].min():.2f}")
    if "--write" in sys.argv:
        q, scale, bias = quantise(*fit(features, np.ones(len(rows), bool)))
        bias -= THRESHOLD  # so the app only has to check the sign
        target = ROOT / "app/src/main/assets/classifier.bin"
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(struct.pack(">ff", scale, bias) + q.tobytes())
        print(f"wrote {target.stat().st_size} bytes, {np.count_nonzero(q)} weights in use")
        # Invented messages with their scores, so a Kotlin test can prove both sides agree.
        samples = [t for s, _, t in rows if s.startswith("invented")] + INVENTED_PAYMENTS
        lines = [f"{score(q * scale, bias, t):.5f}\t{t}" for t in samples]
        (ROOT / "app/src/test/resources").mkdir(parents=True, exist_ok=True)
        (ROOT / "app/src/test/resources/classifier_scores.tsv").write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")
