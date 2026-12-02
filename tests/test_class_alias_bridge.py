import importlib.util
import os
import re
import sys

import pytest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import corpus

PY_ALIASES = os.path.join(corpus.PYTHON_ROOT, "mz_utils", "class_aliases.py")
JAVA_ALIASES = os.path.join(corpus.JAVA_ROOT, "app", "mzgram", "plugins", "ClassAliases.java")
GATE = os.path.join(corpus.JAVA_ROOT, "app", "mzgram", "plugins", "PluginSinkGate.java")

_PAIR = re.compile(r'\{"([^"]+)",\s*"([^"]+)"\}')


def _java_source():
    if not os.path.isfile(JAVA_ALIASES):
        pytest.skip(f"missing {JAVA_ALIASES}")
    with open(JAVA_ALIASES, encoding="utf-8") as handle:
        return handle.read()


def _block(source, name):
    start = source.index(name + " = {")
    end = source.index("};", start)
    return _PAIR.findall(source[start:end])


@pytest.fixture(scope="module")
def python_aliases():
    if not os.path.isfile(PY_ALIASES):
        pytest.skip(f"missing {PY_ALIASES}")
    spec = importlib.util.spec_from_file_location("mzgram_aliases_bridge", PY_ALIASES)
    module = importlib.util.module_from_spec(spec)
    sys.modules["mzgram_aliases_bridge"] = module
    spec.loader.exec_module(module)
    return module


def test_java_exact_table_matches_python(python_aliases):
    java = dict(_block(_java_source(), "EXACT"))
    assert java == dict(python_aliases._EXACT), (
        "alias tables differ: ClassAliases.java and class_aliases.py must "
        "match, otherwise the plugin DEX core and the python side resolve names differently")


def test_java_prefix_table_matches_python(python_aliases):
    java = [tuple(pair) for pair in _block(_java_source(), "PREFIXES")]
    assert java == [tuple(pair) for pair in python_aliases._PREFIXES], (
        "prefix order matters: the first match wins")


def test_every_alias_target_exists_in_our_tree(python_aliases):
    missing = []
    for target in sorted(set(python_aliases._EXACT.values())):
        if target == "org.telegram.messenger.R" or corpus.find_java_source(target):
            continue
        missing.append(target)
    assert not missing, (
        "alias points to a missing class: " + ", ".join(missing) +
        ("" if corpus.MODULE_ROOTS else "; submodules are not checked out"))


def test_class_resolution_hook_falls_back_to_aliases():
    if not os.path.isfile(GATE):
        pytest.skip(f"missing {GATE}")
    with open(GATE, encoding="utf-8") as handle:
        source = handle.read()
    assert "ClassAliases.resolve" in source, (
        "name mapping in Class.forName is gone: plugins with built-in DEX will no longer "
        "find our classes by their MZGram names")
