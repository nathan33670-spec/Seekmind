"""Study of pruned vocabularies for the embedding model (ticket M10-07, ADR-0010, risk R-06).

    python tools/model/study_packs.py [--variants fr-en en es de it] [--sentences 290000]

The multilingual model (multilingual-e5-small, 250,002 tokens) spends most of its size on its embedding
matrix. As antoinelouis/french-me5-small did for French (the `fr` model), each variant keeps only the
tokens that a news corpus of its languages uses (Leipzig corpora, news 2020, 300K sentences) and drops the
other rows of the matrix; the transformer layers are untouched. Each variant is then exported to ONNX and
quantized exactly as build_model.py does, and measured:

- size of model.onnx and vocab.bin;
- fidelity to the full model on held-out sentences of its languages: share of sentences tokenized
  identically, cosine between the two quantized embeddings;
- for the variants that include French or English, Recall@5 and MRR by meaning on testdata/eval, by query
  language (as eval_set.py: without the recurring lines, meaning only);
- latency of one passage of 128 tokens, single thread.

A study only: nothing here enters the build, the lock or the catalog. Outputs go to tools/model/out/study/
(ignored by git); the report is printed and written to tools/model/out/study/report.json.
"""

from __future__ import annotations

import argparse
import json
import tarfile
import time
import urllib.request
from pathlib import Path

import numpy as np

import build_model
import common
import eval_set
import runtime

STUDY = common.OUT / "study"
MULTI = common.MODELS["multi"]
MULTI_WEIGHTS = common.SourceFile(
    "model.safetensors", "1a55775f53449dac10a2bcbc312469fac40b96d53198c407081a831f81c98477"
)
CORPUS_URL = "https://downloads.wortschatz-leipzig.de/corpora/{lang}_news_2020_300K.tar.gz"
VARIANTS = {
    "fr-en": ("fra", "eng"),
    "en": ("eng",),
    "es": ("spa",),
    "de": ("deu",),
    "it": ("ita",),
}
HELD_OUT = 1_000
LATENCY_TOKENS = 128
LATENCY_RUNS = 30


def corpus(lang: str) -> list[str]:
    """The sentences of the Leipzig news 2020 corpus of `lang` (300K), downloaded once."""
    cache = common.CACHE / "leipzig"
    cache.mkdir(parents=True, exist_ok=True)
    archive = cache / f"{lang}_news_2020_300K.tar.gz"
    if not archive.exists():
        print(f"downloading {archive.name}")
        urllib.request.urlretrieve(CORPUS_URL.format(lang=lang), archive)
    print(f"{lang}: corpus {common.sha256(archive)}")
    with tarfile.open(archive) as tar:
        member = next(m for m in tar.getmembers() if m.name.endswith("-sentences.txt"))
        text = tar.extractfile(member).read().decode("utf-8")
    return [line.split("\t", 1)[1] for line in text.splitlines() if "\t" in line]


def full_tokenizer_json() -> dict:
    return json.loads(common.fetch(MULTI, MULTI.tokenizer).read_text(encoding="utf-8"))


def used_ids(sentences: list[str]) -> set[int]:
    """The token ids of the full tokenizer that `sentences` use, as passages and queries."""
    from tokenizers import Tokenizer

    tokenizer = Tokenizer.from_file(str(common.fetch(MULTI, MULTI.tokenizer)))
    tokenizer.no_padding()
    tokenizer.no_truncation()
    ids: set[int] = set()
    batch = 4_096
    for start in range(0, len(sentences), batch):
        for kind in ("passage", "query"):
            texts = [runtime.prefixed(kind, s) for s in sentences[start:start + batch]]
            for encoding in tokenizer.encode_batch(texts):
                ids.update(encoding.ids)
    return ids


def prune(name: str, keep: list[int]) -> Path:
    """The pruned tokenizer.json, config.json and weights of a variant, in a model directory."""
    import torch
    from transformers import AutoModel

    target = STUDY / name / "hf"
    target.mkdir(parents=True, exist_ok=True)
    weights = common.fetch(MULTI, MULTI_WEIGHTS)
    common.fetch(MULTI, MULTI.config)
    model = AutoModel.from_pretrained(weights.parent, local_files_only=True).eval()
    old = model.get_input_embeddings().weight.data
    new = torch.nn.Embedding(len(keep), old.shape[1], padding_idx=model.config.pad_token_id)
    new.weight.data = old[torch.tensor(keep)].clone()
    model.set_input_embeddings(new)
    model.config.vocab_size = len(keep)
    model.save_pretrained(target)

    tok = full_tokenizer_json()
    remap = {old_id: new_id for new_id, old_id in enumerate(keep)}
    tok["model"]["vocab"] = [tok["model"]["vocab"][i] for i in keep]
    tok["model"]["unk_id"] = remap[tok["model"]["unk_id"]]
    for added in tok.get("added_tokens", []):
        added["id"] = remap[added["id"]]
    post = tok.get("post_processor") or {}
    for special in (post.get("special_tokens") or {}).values():
        special["ids"] = [remap[i] for i in special["ids"]]
    (target / "tokenizer.json").write_text(json.dumps(tok, ensure_ascii=False), encoding="utf-8")
    return target


def export(hf_dir: Path, fp32: Path) -> None:
    """ONNX export of a model directory, as build_model.export_fr does for `fr`."""
    import torch
    from transformers import AutoModel

    model = AutoModel.from_pretrained(hf_dir, local_files_only=True).eval()

    class Encoder(torch.nn.Module):
        def __init__(self, inner: torch.nn.Module) -> None:
            super().__init__()
            self.inner = inner

        def forward(self, input_ids: torch.Tensor, attention_mask: torch.Tensor) -> torch.Tensor:
            return self.inner(input_ids=input_ids, attention_mask=attention_mask).last_hidden_state

    ids = torch.tensor([[0, 10, 20, 30, 2]], dtype=torch.int64)
    with torch.no_grad():
        torch.onnx.export(
            Encoder(model),
            (ids, torch.ones_like(ids)),
            str(fp32),
            input_names=["input_ids", "attention_mask"],
            output_names=["last_hidden_state"],
            dynamic_axes={
                "input_ids": {0: "batch", 1: "sequence"},
                "attention_mask": {0: "batch", 1: "sequence"},
                "last_hidden_state": {0: "batch", 1: "sequence"},
            },
            opset_version=build_model.OPSET,
            do_constant_folding=True,
            dynamo=False,
        )


def tokenizer_at(path: Path, max_tokens: int | None):
    from tokenizers import Tokenizer

    instance = Tokenizer.from_file(str(path))
    instance.no_padding()
    if max_tokens is None:
        instance.no_truncation()
    else:
        instance.enable_truncation(max_length=max_tokens)
    return instance


def fidelity(variant: dict, reference: dict, sentences: list[str]) -> tuple[float, float]:
    """Share of `sentences` tokenized identically (as text), and mean cosine of the two embeddings."""
    same = 0
    cosines = []
    for sentence in sentences:
        text = runtime.prefixed("passage", sentence)
        a = variant["tok"].encode(text)
        b = reference["tok"].encode(text)
        same += a.tokens == b.tokens
        cosines.append(float(runtime.embed_ids(variant["session"], a.ids) @ runtime.embed_ids(reference["session"], b.ids)))
    return same / len(sentences), float(np.mean(cosines))


def search_eval(model: dict) -> dict[str, dict[str, float]]:
    """Recall@5 and MRR by meaning on testdata/eval, by query language (eval_set.py's protocol)."""
    corpus_items = eval_set.read("corpus.jsonl")
    queries = [q for q in eval_set.read("queries.jsonl") if "meta" not in q]
    texts = eval_set.without_recurring_lines(corpus_items)
    passage_tok = model["passage_tok"]
    query_tok = model["query_tok"]
    passages = np.stack([
        runtime.embed_ids(model["session"], passage_tok.encode(runtime.prefixed("passage", texts[i["key"]])).ids)
        for i in corpus_items
    ])
    keys = [i["key"] for i in corpus_items]
    results: dict[str, list[tuple[bool, float]]] = {}
    for query in queries:
        vector = runtime.embed_ids(model["session"], query_tok.encode(runtime.prefixed("query", query["text"])).ids)
        order = np.argsort(-(passages @ vector))
        ranks = [r for r, i in enumerate(order) if keys[i] in query["expected"]]
        first = ranks[0] + 1 if ranks else None
        outcome = (first is not None and first <= 5, 1.0 / first if first else 0.0)
        for group in ("all", query["lang"]):
            results.setdefault(group, []).append(outcome)
    return {
        group: {
            "recall5": round(sum(r for r, _ in rows) / len(rows), 3),
            "mrr": round(sum(m for _, m in rows) / len(rows), 3),
            "queries": len(rows),
        }
        for group, rows in results.items()
    }


def latency_ms(session) -> float:
    ids = [0] + [100 + i for i in range(LATENCY_TOKENS - 2)] + [2]
    runtime.embed_ids(session, ids)
    start = time.perf_counter()
    for _ in range(LATENCY_RUNS):
        runtime.embed_ids(session, ids)
    return (time.perf_counter() - start) / LATENCY_RUNS * 1000


def loaded(model_path: Path, tokenizer_path: Path) -> dict:
    return {
        "session": runtime.session(model_path),
        "tok": tokenizer_at(tokenizer_path, None),
        "passage_tok": tokenizer_at(tokenizer_path, runtime.max_tokens("passage")),
        "query_tok": tokenizer_at(tokenizer_path, runtime.max_tokens("query")),
    }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--variants", nargs="+", default=list(VARIANTS), choices=list(VARIANTS))
    parser.add_argument("--sentences", type=int, default=290_000, help="sentences per language for the vocabulary")
    args = parser.parse_args()
    STUDY.mkdir(parents=True, exist_ok=True)

    sentences = {lang: corpus(lang) for lang in sorted({l for v in args.variants for l in VARIANTS[v]})}
    reference = loaded(MULTI.out_dir / common.MODEL_FILE, common.fetch(MULTI, MULTI.tokenizer))
    fr = loaded(common.MODELS["fr"].out_dir / common.MODEL_FILE, common.fetch(common.MODELS["fr"], common.MODELS["fr"].tokenizer))
    # <s>, <pad>, </s>, <unk> and the other added tokens (<mask>): kept whatever the corpora use.
    specials = sorted({0, 1, 2, 3} | {t["id"] for t in full_tokenizer_json().get("added_tokens", [])})
    report: dict[str, dict] = {
        "multi": {
            "tokens": MULTI.vocab_size,
            "modelBytes": (MULTI.out_dir / common.MODEL_FILE).stat().st_size,
            "vocabBytes": (MULTI.out_dir / common.VOCAB_FILE).stat().st_size,
            "latencyMs": round(latency_ms(reference["session"]), 1),
            "search": search_eval(reference),
        },
        "fr": {
            "tokens": common.MODELS["fr"].vocab_size,
            "modelBytes": (common.MODELS["fr"].out_dir / common.MODEL_FILE).stat().st_size,
            "vocabBytes": (common.MODELS["fr"].out_dir / common.VOCAB_FILE).stat().st_size,
            "latencyMs": round(latency_ms(fr["session"]), 1),
            "search": search_eval(fr),
            "fidelity": {
                lang: dict(zip(("sameTokens", "cosine"), map(lambda x: round(x, 4), fidelity(fr, reference, sentences[lang][-HELD_OUT:]))))
                for lang in sentences
            },
        },
    }
    for name in args.variants:
        langs = VARIANTS[name]
        keep: set[int] = set(specials)
        for lang in langs:
            keep |= used_ids(sentences[lang][: args.sentences])
        ids = sorted(keep)
        print(f"{name}: {len(ids)} tokens kept of {MULTI.vocab_size}")
        hf_dir = prune(name, ids)
        out = STUDY / name
        fp32 = out / common.FP32_FILE
        export(hf_dir, fp32)
        build_model.quantize(fp32, out / common.MODEL_FILE)
        tok_json = json.loads((hf_dir / "tokenizer.json").read_text(encoding="utf-8"))
        (out / common.VOCAB_FILE).write_bytes(common.encode_vocab(common.unigram_pieces(tok_json)))
        fp32.unlink()
        variant = loaded(out / common.MODEL_FILE, hf_dir / "tokenizer.json")
        entry = {
            "tokens": len(ids),
            "modelBytes": (out / common.MODEL_FILE).stat().st_size,
            "vocabBytes": (out / common.VOCAB_FILE).stat().st_size,
            "latencyMs": round(latency_ms(variant["session"]), 1),
            "fidelity": {
                lang: dict(zip(("sameTokens", "cosine"), map(lambda x: round(x, 4), fidelity(variant, reference, sentences[lang][-HELD_OUT:]))))
                for lang in langs
            },
        }
        if set(langs) & {"fra", "eng"}:
            entry["search"] = search_eval(variant)
        report[name] = entry
        print(json.dumps({name: entry}, ensure_ascii=False))
    common.write_json(STUDY / "report.json", report)
    print(json.dumps(report, ensure_ascii=False, indent=1))


if __name__ == "__main__":
    main()
