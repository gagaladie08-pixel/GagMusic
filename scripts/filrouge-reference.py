"""Writes the token ids of the official tokenizers, so the Kotlin ones can be compared on a device."""
import hashlib, json, pathlib, urllib.request
from tokenizers import Tokenizer

TEXTS = [
    "query: une rupture amoureuse qui fait mal",
    "passage: I miss you every night, since you walked away",
    "passage: 네가 떠난 뒤로 나는 매일 밤 울어",
    "passage: Desde que te fuiste no puedo dormir, ¡corazón!",
    "title: none | text: L'été s'achève... 100% déçu (œuvre) 🎵",
]
REPOS = {
    "E5_SMALL": ("Xenova/multilingual-e5-small", "761b726dd34fb83930e26aab4e9ac3899aa1fa78"),
    "GEMMA": ("onnx-community/embeddinggemma-300m-ONNX", "5090578d9565bb06545b4552f76e6bc2c93e4a66"),
}

out = {"texts": TEXTS}
for name, (repo, revision) in REPOS.items():
    info = json.load(urllib.request.urlopen(f"https://huggingface.co/api/models/{repo}/revision/{revision}?blobs=true"))
    print(name, "revision", info["sha"])
    for file in info["siblings"]:
        if file["rfilename"] in ("tokenizer.json", "onnx/model_quantized.onnx", "onnx/model_quantized.onnx_data"):
            print(" ", file["rfilename"], file.get("size"), (file.get("lfs") or {}).get("sha256"), file.get("blobId"))
    path, _ = urllib.request.urlretrieve(f"https://huggingface.co/{repo}/resolve/{revision}/tokenizer.json")
    tokenizer = Tokenizer.from_file(path)
    print(" ", "tokenizer sha256", hashlib.sha256(pathlib.Path(path).read_bytes()).hexdigest(), pathlib.Path(path).stat().st_size)
    out[name] = [tokenizer.encode(text).ids for text in TEXTS]
target = pathlib.Path("app/src/androidTest/assets/filrouge_ids.json")
target.parent.mkdir(parents=True, exist_ok=True)
target.write_text(json.dumps(out, ensure_ascii=False))
