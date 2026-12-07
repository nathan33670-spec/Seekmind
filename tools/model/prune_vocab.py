"""Vocabulary pruning of an embedding model (ADR-0013, docs/specs/embeddings.md §2).

    python tools/model/prune_vocab.py --model fr

The multilingual model spends most of its size on its embedding matrix (250,002 tokens). A pruned model keeps
only the tokens that its corpora use, tokenized as passages and as queries, plus the special and added tokens,
in their original order; the rows of the other tokens are dropped and the transformer layers are untouched.
The output is a model directory (config.json, model.safetensors, tokenizer.json) in tools/model/out/<id>/hf/,
which build_model.py exports to ONNX. Every input is pinned: weights, tokenizer and corpus archives.
"""

from __future__ import annotations

import argparse
import json
import tarfile
import urllib.request
from pathlib import Path

import common

STAMP = "pruning.json"


def corpus(source: common.ModelSource, corpus: common.Corpus) -> list[str]:
    """The sentences of a pinned corpus, in file order, downloaded once."""
    cache = common.CACHE / "leipzig"
    cache.mkdir(parents=True, exist_ok=True)
    archive = cache / f"{corpus.name}.tar.gz"
    if not archive.exists():
        print(f"{source.id}: downloading {corpus.url}")
        urllib.request.urlretrieve(corpus.url, archive)
    actual = common.sha256(archive)
    if actual != corpus.sha256:
        raise SystemExit(f"{corpus.url}: SHA-256 {actual}, expected {corpus.sha256}")
    with tarfile.open(archive) as tar:
        member = next(m for m in tar.getmembers() if m.name.endswith("-sentences.txt"))
        text = tar.extractfile(member).read().decode("utf-8")
    return [line.split("\t", 1)[1] for line in text.splitlines() if "\t" in line]


def kept_ids(source: common.ModelSource) -> list[int]:
    """The ids of the full tokenizer that the model keeps, in increasing order."""
    from tokenizers import Tokenizer

    pruning = source.pruning
    full = common.fetch(source, source.tokenizer)
    tokenizer = Tokenizer.from_file(str(full))
    tokenizer.no_padding()
    tokenizer.no_truncation()
    # <s>, <pad>, </s>, <unk> and the other added tokens (<mask>): kept whatever the corpora use.
    added = json.loads(full.read_text(encoding="utf-8")).get("added_tokens", [])
    keep = {0, 1, 2, 3} | {token["id"] for token in added}
    batch = 4_096
    for item in pruning.corpora:
        sentences = corpus(source, item)[: pruning.sentences]
        for start in range(0, len(sentences), batch):
            for kind in ("passage", "query"):
                texts = [common.PREFIXES[kind] + s for s in sentences[start : start + batch]]
                for encoding in tokenizer.encode_batch(texts):
                    keep.update(encoding.ids)
    return sorted(keep)


def pruned(source: common.ModelSource) -> Path:
    """The pruned model directory of `source`, built once for its pinned inputs."""
    target = common.OUT / source.id / "hf"
    stamp = {
        "weightsSha256": source.weights.sha256,
        "tokenizerSha256": source.tokenizer.sha256,
        "corpora": [item.sha256 for item in source.pruning.corpora],
        "sentences": source.pruning.sentences,
    }
    if (target / STAMP).exists() and json.loads((target / STAMP).read_text(encoding="utf-8")) == stamp:
        return target
    keep = kept_ids(source)
    if len(keep) != source.vocab_size:
        raise SystemExit(f"{source.id}: {len(keep)} tokens kept, expected {source.vocab_size}")
    print(f"{source.id}: keeping {len(keep)} tokens")
    write_model(source, keep, target)
    write_tokenizer(source, keep, target)
    common.write_json(target / STAMP, stamp)
    return target


def write_model(source: common.ModelSource, keep: list[int], target: Path) -> None:
    import torch
    from transformers import AutoModel

    weights = common.fetch(source, source.weights)
    common.fetch(source, source.config)
    model = AutoModel.from_pretrained(weights.parent, local_files_only=True).eval()
    full = model.get_input_embeddings().weight.data
    rows = torch.nn.Embedding(len(keep), full.shape[1], padding_idx=model.config.pad_token_id)
    rows.weight.data = full[torch.tensor(keep)].clone()
    model.set_input_embeddings(rows)
    model.config.vocab_size = len(keep)
    model.save_pretrained(target)


def write_tokenizer(source: common.ModelSource, keep: list[int], target: Path) -> None:
    """The tokenizer.json of the pruned model: the same pipeline, the kept pieces renumbered in order."""
    tokenizer = json.loads(common.fetch(source, source.tokenizer).read_text(encoding="utf-8"))
    remap = {old: new for new, old in enumerate(keep)}
    tokenizer["model"]["vocab"] = [tokenizer["model"]["vocab"][i] for i in keep]
    tokenizer["model"]["unk_id"] = remap[tokenizer["model"]["unk_id"]]
    for added in tokenizer.get("added_tokens", []):
        added["id"] = remap[added["id"]]
    post = tokenizer.get("post_processor") or {}
    for special in (post.get("special_tokens") or {}).values():
        special["ids"] = [remap[i] for i in special["ids"]]
    (target / "tokenizer.json").write_text(json.dumps(tokenizer, ensure_ascii=False), encoding="utf-8")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    pruned_models = sorted(name for name, source in common.MODELS.items() if source.pruning)
    parser.add_argument("--model", required=True, choices=pruned_models)
    args = parser.parse_args()
    print(f"{args.model}: {pruned(common.model(args.model)).relative_to(common.REPO)}")


if __name__ == "__main__":
    main()
