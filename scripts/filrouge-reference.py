"""Writes the token ids of the official tokenizers, so the Kotlin ones can be compared on a device."""
import json, pathlib, urllib.request
from tokenizers import Tokenizer

TEXTS = [
    "query: une rupture amoureuse qui fait mal",
    "passage: I miss you every night, since you walked away",
    "passage: 네가 떠난 뒤로 나는 매일 밤 울어",
    "passage: Desde que te fuiste no puedo dormir, ¡corazón!",
    "title: none | text: L'été s'achève... 100% déçu (œuvre) 🎵",
]
REPOS = {"E5_SMALL": "Xenova/multilingual-e5-small", "GEMMA": "onnx-community/embeddinggemma-300m-ONNX"}

out = {"texts": TEXTS}
for name, repo in REPOS.items():
    info = json.load(urllib.request.urlopen(f"https://huggingface.co/api/models/{repo}?blobs=true"))
    print(name, "revision", info["sha"])
    for file in info["siblings"]:
        if file["rfilename"] in ("tokenizer.json", "onnx/model_quantized.onnx", "onnx/model_quantized.onnx_data"):
            print(" ", file["rfilename"], file.get("size"))
    path, _ = urllib.request.urlretrieve(f"https://huggingface.co/{repo}/resolve/main/tokenizer.json")
    tokenizer = Tokenizer.from_file(path)
    out[name] = [tokenizer.encode(text).ids for text in TEXTS]
pathlib.Path("app/src/androidTest/assets/filrouge_ids.json").write_text(json.dumps(out, ensure_ascii=False))
