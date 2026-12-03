import re

import common
import eval_set


def test_two_lost_queries_pass():
    assert eval_set.excess_loss(69, 67) is None


def test_a_third_lost_query_fails():
    assert eval_set.excess_loss(69, 66) == "quantization loses 3 queries (> 2)"


def test_a_gain_passes():
    assert eval_set.excess_loss(67, 69) is None


def _capture(key, package, at, text):
    return {"key": key, "package": package, "lastSeenAt": at, "text": text}


def test_the_lines_recurring_in_an_application_are_left_out():
    # Twelve screens of one application, ten with its tab bar: the bar is recurring (> 60 %), the content is not.
    corpus = [
        _capture(f"a{i}", "app.tabs", i, f"Contenu {i}\nAccueil\nProfil" if i < 10 else f"Contenu {i}")
        for i in range(12)
    ]
    texts = eval_set.without_recurring_lines(corpus)
    assert texts["a0"] == "Contenu 0"
    assert texts["a11"] == "Contenu 11"


def test_an_application_with_few_captures_keeps_all_its_lines():
    corpus = [_capture(f"b{i}", "app.small", i, "Accueil\nTexte") for i in range(eval_set.RECURRING_MIN_CAPTURES - 1)]
    assert eval_set.without_recurring_lines(corpus)["b0"] == "Accueil\nTexte"


def test_long_lines_are_never_recurring():
    long = "x" * (eval_set.RECURRING_MAX_LINE_CHARS + 1)
    corpus = [_capture(f"c{i}", "app.long", i, f"{long}\nLigne {i}") for i in range(12)]
    assert eval_set.without_recurring_lines(corpus)["c0"] == f"{long}\nLigne 0"


def test_the_constants_are_those_of_index_config():
    configs = (
        common.REPO / "core/model/src/main/kotlin/fr/corsicajack/seekmind/core/model/config/Configs.kt"
    ).read_text(encoding="utf-8")

    def value(name: str) -> str:
        return re.search(rf"val {name}: \w+ = ([0-9.]+)", configs).group(1)

    assert int(value("recurringWindow")) == eval_set.RECURRING_WINDOW
    assert float(value("recurringShare")) == eval_set.RECURRING_SHARE
    assert int(value("recurringMaxLineChars")) == eval_set.RECURRING_MAX_LINE_CHARS
    assert int(value("recurringMinCaptures")) == eval_set.RECURRING_MIN_CAPTURES


def test_lines_and_length_are_counted_as_kotlin_does():
    assert eval_set._lines("a\r\nb\rc\u2028d") == ["a", "b", "c\u2028d"]
    emoji_line = "😀" * 20  # 20 code points, 40 UTF-16 units
    assert eval_set._short(emoji_line) == emoji_line
    assert eval_set._short("😀" * 21) is None
