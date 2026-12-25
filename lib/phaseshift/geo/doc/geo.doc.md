# geo

Instruction set `/phaseshift/geo`

The GeoJSON (RFC 7946) data model as mtron types, ported from the Java `geoInstSet` at `/m/math/geo`. A point is a coordinate pair or triple, a line is an ordered list of points, and a polygon is a list of lines. The kind is the type, so a value carries no `type` or `coordinates` key. The geodesic and planar measures `distance`, `length`, and `area` are ported. The Java set's remaining instructions (`coordinates`, `wkt`, `has`, `inside`, and the `as` doors) are not ported yet.

## Types

| Type | Shape |
| --- | --- |
| `geo:geometry` | `lst::T` — the nominal base of every geometry; declares no poly |
| `geo:bbox` | `lst::T` — the nominal base of an envelope; declares no poly |
| `geo:point` | `geometry::T[?[real::T,real::T,real{?}::T]]` — `[λ, φ]` or `[λ, φ, h]` |
| `geo:line` | `geometry::T[?[point{+}::T]]` — an ordered list of points |
| `geo:polygon` | `geometry::T[?[line{+}::T]]` — a shell line followed by zero or more hole lines |
| `geo:bbox2d` | `bbox::T[?[real::T,real::T,real::T,real::T]]` — `[λmin, φmin, λmax, φmax]` |
| `geo:bbox3d` | `bbox::T[?[real::T,real::T,real::T,real::T,real::T,real::T]]` — `[λmin, φmin, hmin, λmax, φmax, hmax]` |

There is no `position`, `multipoint`, `multilinestring`, `multipolygon`, `geometrycollection`, or `feature` type. A multi-point is a bag of points (`point{2,}::T`), a multi-line a bag of lines, and a collection a bag of geometries — coefficients, not types. A feature is a rec with a `geo:`-prefixed fiber.

## Loading

```mtron_pre
import(*<lib:phaseshift/geo/geo.instset.mtron>,geo)
```

## Maintaining this guide

Keep the worked session alongside the module tests so the examples follow the public instructions. To inspect the generated declaration reference, point `mdoc` at a separate output directory. Its default destination is the directory containing this authored guide and its HTML edition.

```mtron
mdoc::[module=><fs:lib/phaseshift/geo/geo.instset.mtron>,output=><fs:/tmp/geo-reference/>].run()
```
