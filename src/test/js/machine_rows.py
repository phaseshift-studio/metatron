"""The shared rows (src/test/resources), which a browser check's fake machine answers with: an obj as the machine writes
it in x-mtron+json (lossless_json/rows.csv), the text it lays that obj out as (pretty.csv), the names it writes ids by
(redirect.csv), and what the page asks for its names (portal/names.csv)."""
import json
import pathlib

RESOURCES = pathlib.Path(__file__).resolve().parents[1] / "resources"


def rows(path):
    """a shared row file's rows, each a list of its cells, as @CsvFileSource(delimiter = '%') reads them"""
    for line in (RESOURCES / path).read_text().splitlines():
        line = line.strip()
        if line and not line.startswith("#"):
            yield [cell.strip() for cell in line.split("%")]


def machine_json(spelling):
    """the machine's x-mtron+json of the obj it spells so"""
    return next(json_text for written, json_text in rows("lossless_json/rows.csv") if written == spelling)


def laid_out(json_text):
    """the text the machine lays that json's obj out as"""
    return next(pretty for written, pretty in rows("lossless_json/pretty.csv") if written == json_text).replace("\\n", "\n")


def names_json():
    """a names table in the structure *<::instset/redirect> returns (a rec, name => home), built here from the names the rows
    are written with (redirect.csv), which LosslessJsonRowsTest holds to the machine's table"""
    def uri(text):
        return {"_bid": "/m/uri", "_tid": {"uri": "/m/uri"}, "_value": text}
    return json.dumps({"_bid": "/m/rec", "_tid": {"uri": "/m/rec"},
                       "_value": [[uri(name), uri(home)] for name, home in rows("lossless_json/redirect.csv")]},
                      separators=(",", ":"))
