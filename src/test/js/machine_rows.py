"""The machine's own rows (src/test/resources/lossless_json), which a browser check's fake machine answers with: an obj
as the machine writes it in x-mtron+json (rows.csv), the text it lays that obj out as (pretty.csv), and the names it
writes ids by (redirect.csv), which a machine answers *<::mem/redirect> with."""
import json
import pathlib

ROWS = pathlib.Path(__file__).resolve().parents[1] / "resources/lossless_json"


def rows(name):
    for line in (ROWS / name).read_text().splitlines():
        line = line.strip()
        if line and not line.startswith("#"):
            yield [cell.strip() for cell in line.split("%")]


def machine_json(spelling):
    """the machine's x-mtron+json of the obj it spells so"""
    return next(json_text for written, json_text in rows("rows.csv") if written == spelling)


def laid_out(json_text):
    """the text the machine lays that json's obj out as"""
    return next(pretty for written, pretty in rows("pretty.csv") if written == json_text).replace("\\n", "\n")


def names_json():
    """the machine's names the rows are written with, as its *<::mem/redirect> answers them: a rec, name => home"""
    def uri(text):
        return {"_bid": "/m/uri", "_tid": {"uri": "/m/uri"}, "_value": text}
    return json.dumps({"_bid": "/m/rec", "_tid": {"uri": "/m/rec"},
                       "_value": [[uri(name), uri(home)] for name, home in rows("redirect.csv")]}, separators=(",", ":"))
