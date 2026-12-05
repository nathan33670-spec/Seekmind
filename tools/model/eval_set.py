"""Non-regression of the quantized model on the search evaluation set (ticket M5-07, task 5).

    python tools/model/eval_set.py --model fr|multi

Ranks the 298 captures of testdata/eval/corpus.jsonl by cosine with each of the 80 queries of
testdata/eval/queries.jsonl, with the original (fp32) and the quantized model, and compares their
Recall@5. The captures are embedded without the lines recurring in their application (tab bars, menus),
which the application keeps out of the vectors (ticket M10-03). Meaning only, without the time and application filters of the real search: it measures what
quantization costs, not the search itself (that is SearchEvalDeviceTest, on a device). Called by
verify.py, hence by build_model.py, with strict=True: the build fails when the quantized model finds fewer
queries than the original, by more than MAX_LOST_QUERIES (docs/specs/embeddings.md §2). Without --strict, the command line only reports the loss.
"""

from __future__ import annotations

import argparse
import json

import numpy as np

import common
import runtime

EVAL = common.REPO / "testdata" / "eval"
# Net number of queries the quantized model may lose (decision of the project owner, 15 November 2026):
# a count rather than a fraction, so that it does not drift when the evaluation set changes size.
MAX_LOST_QUERIES = 2


# The filter of recurring lines (docs/specs/indexation.md §5.1, ticket M10-03), with the values of IndexConfig
# (core/model/.../config/Configs.kt; tests/test_eval_set.py fails if they part ways):
# a short line found in more than RECURRING_SHARE of an application's last RECURRING_WINDOW captures stays out
# of the vectors. The passages embedded here are those of the application, as SearchEvalDeviceTest does.
RECURRING_WINDOW = 50
RECURRING_SHARE = 0.6
RECURRING_MAX_LINE_CHARS = 40
RECURRING_MIN_CAPTURES = 10


def read(name: str) -> list[dict]:
    lines = (EVAL / name).read_text(encoding="utf-8").splitlines()
    return [json.loads(line) for line in lines if line.strip()]


def _lines(text: str) -> list[str]:
    """The lines of a text as Kotlin's String.lines() cuts them: on \\n, \\r\\n and \\r only."""
    return text.replace("\r\n", "\n").replace("\r", "\n").split("\n")


def _utf16_length(text: str) -> int:
    """The length Kotlin's String.length gives: UTF-16 code units, two for a character beyond the BMP."""
    return len(text.encode("utf-16-le")) // 2


def _short(line: str) -> str | None:
    """A short line, trimmed; None for a blank or long one, which is never recurring."""
    trimmed = line.strip()
    return trimmed if trimmed and _utf16_length(trimmed) <= RECURRING_MAX_LINE_CHARS else None


def without_recurring_lines(corpus: list[dict]) -> dict[str, str]:
    """The text embedded for each capture, by key: without the lines recurring in its application, in the
    established state (each application's history learnt from the whole corpus first), as in
    SearchEvalDeviceTest (RecurringLines, core:common)."""
    histories: dict[str, list[set[str]]] = {}
    for item in sorted(corpus, key=lambda i: i["lastSeenAt"]):
        lines = {key for key in map(_short, _lines(item["text"])) if key is not None}
        history = histories.setdefault(item["package"], [])
        history.append(lines)
        del history[:-RECURRING_WINDOW]
    recurring: dict[str, set[str]] = {}
    for package, history in histories.items():
        if len(history) < RECURRING_MIN_CAPTURES:
            recurring[package] = set()
            continue
        counts: dict[str, int] = {}
        for lines in history:
            for line in lines:
                counts[line] = counts.get(line, 0) + 1
        recurring[package] = {line for line, n in counts.items() if n > RECURRING_SHARE * len(history)}
    return {
        item["key"]: "\n".join(
            line for line in _lines(item["text"]) if _short(line) not in recurring[item["package"]]
        )
        for item in corpus
    }


def found5(source: common.ModelSource, model_file: str) -> tuple[int, int]:
    """Queries with an expected capture among the five best, and the number of queries."""
    corpus = read("corpus.jsonl")
    queries = [q for q in read("queries.jsonl") if "meta" not in q]
    session = runtime.session(source.out_dir / model_file)
    passage_tok = runtime.tokenizer(source, runtime.max_tokens("passage"))
    query_tok = runtime.tokenizer(source, runtime.max_tokens("query"))
    texts = without_recurring_lines(corpus)
    passages = np.stack([
        runtime.embed_ids(session, passage_tok.encode(runtime.prefixed("passage", texts[item["key"]])).ids)
        for item in corpus
    ])
    keys = [item["key"] for item in corpus]
    found = 0
    for query in queries:
        vector = runtime.embed_ids(session, query_tok.encode(runtime.prefixed("query", query["text"])).ids)
        top = np.argsort(-(passages @ vector))[:5]
        found += any(keys[i] in query["expected"] for i in top)
    return found, len(queries)


def excess_loss(original_found: int, quantized_found: int) -> str | None:
    """Why the quantized model fails the check, or None."""
    lost = original_found - quantized_found
    if lost > MAX_LOST_QUERIES:
        return f"quantization loses {lost} queries (> {MAX_LOST_QUERIES})"
    return None


def check(source: common.ModelSource, strict: bool = False) -> tuple[float, float]:
    original, total = found5(source, common.FP32_FILE)
    quantized, _ = found5(source, common.MODEL_FILE)
    print(
        f"{source.id}: Recall@5 by meaning on testdata/eval, original {original / total:.3f}, "
        f"quantized {quantized / total:.3f} ({original - quantized} of {total} queries lost)"
    )
    if (failure := excess_loss(original, quantized)) is not None:
        message = f"{source.id}: {failure}"
        if strict:
            raise SystemExit(message)
        print(f"WARNING {message}")
    return original / total, quantized / total


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--model", required=True, choices=sorted(common.MODELS))
    parser.add_argument("--strict", action="store_true", help=f"fail when quantization loses more than {MAX_LOST_QUERIES} queries")
    args = parser.parse_args()
    check(common.model(args.model), strict=args.strict)


if __name__ == "__main__":
    main()
