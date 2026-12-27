# geo

Instruction set `/phaseshift/geo`

How far is the walk from the gate to the lookout? Which observations fall inside the park but outside its pond? How much land remains, and where is its center? Run the examples in order in one mtron session with the module library mounted at `lib:`.

```mtron_pre
[NO_OUTPUT] import(<lib:phaseshift/geo/geo.instset.mtron>,geo)
```

A point stores longitude first, latitude second, both in degrees. A third real can carry altitude. A line stores points in order. A polygon stores its outer ring first, followed by any holes. The type carries the shape, so the values need no `type` or `coordinates` fields.

## A walk with a turn

Start at the gate $A$, walk east to $B$, then north to the lookout $C$. Each leg spans 0.02 degrees near the equator. Save the walk at `trail` and read it back with `*trail`.

```mtron_pre
geo:line::[[0.0,0.0],[0.02,0.0],[0.02,0.02]]@trail
*trail.geo:coordinates()
*trail.geo:length()
geo:point::[0.0,0.0].geo:distance(geo:point::[0.02,0.02])
```

```tikcd alt="The walk follows two sides of a square from A through B to C. The dashed diagonal connects A directly to C."
\begin{tikzpicture}[>=stealth,font=\small,x=2.25cm,y=1.65cm]
  \coordinate (A) at (0,0);
  \coordinate (B) at (2,0);
  \coordinate (C) at (2,2);
  \draw[thin,dotted] (A) -- (0,2) -- (C);
  \draw[thick,dashed] (A) -- node[above,sloped] {$3.15$ km} (C);
  \draw[very thick,cyan!65!white,->] (A) -- node[below] {$2.22$ km} (B);
  \draw[very thick,cyan!65!white,->] (B) -- node[right] {$2.22$ km} (C);
  \foreach \p in {A,B,C} \fill (\p) circle (1.8pt);
  \node[left] at (A) {$A$ gate};
  \node[right] at (B) {$B$ turn};
  \node[above] at (C) {$C$ lookout};
\end{tikzpicture}
```

The walk is about **4,448 m**. The two endpoints are about **3,145 m** apart. Both answers use the **haversine** formula. For each pair of points the module converts angular differences to radians, finds the central angle between the points and multiplies it by the mean Earth radius of 6,371,008.8 m. `geo:length()` sums that distance over consecutive pairs. To measure a shortcut, pass the two endpoints to `geo:distance()`.

A line and its envelope answer different questions. The envelope gives the southwest and northeast corners of a map view. Converting the line to a point gives the arithmetic mean of its stored positions.

```mtron_pre
*trail.as(geo:bbox2d::T)
*trail.as(geo:point::T)
geo:bbox3d::[0.0,0.0,15.0,0.02,0.02,90.0].as(geo:bbox2d::T)
```

The middle of the walk is the turn at $B$. The mean is near `[0.01333,0.00667]`, off the trail. Adding samples along one leg pulls the mean toward that leg. Use the envelope to fit the whole trail on a map and the mean when every observation should have equal weight.

## A park with a pond

In the next two figures, **one grid unit is 0.01 degrees**. The park spans six units east and four north. The pond occupies the rectangle from $(3,1)$ to $(5,3)$. Both rings repeat their first point at the end.

```mtron_pre
geo:polygon::[[[0.0,0.0],[0.06,0.0],[0.06,0.04],[0.0,0.04],[0.0,0.0]],[[0.03,0.01],[0.03,0.03],[0.05,0.03],[0.05,0.01],[0.03,0.01]]]@park
geo:point::[0.01,0.015]@oak
geo:point::[0.04,0.025]@buoy
```

### Which observations are on land?

```tikcd alt="A ray east from the oak crosses both pond edges and the park boundary. A ray from the buoy crosses one pond edge and the park boundary."
\begin{tikzpicture}[>=stealth,font=\small,x=1.12cm,y=0.88cm]
  \draw[step=1,thin,opacity=.20] (0,0) grid (6,4);
  \draw[thick] (0,0) rectangle (6,4);
  \draw[thick,cyan!65!white,fill=cyan,fill opacity=.16] (3,1) rectangle (5,3);
  \foreach \x in {0,...,6} \node[below] at (\x,0) {$\x$};
  \foreach \y in {1,...,4} \node[left] at (0,\y) {$\y$};
  \foreach \x/\y/\label/\n in {1/1.5/oak/3,4/2.5/buoy/2}{
    \fill (\x,\y) circle (2pt) node[above left] {\label};
    \draw[dashed,->] (\x,\y) -- (6.6,\y) node[right] {$\n$ crossings};
  }
  \foreach \x/\y in {3/1.5,5/1.5,6/1.5,5/2.5,6/2.5}
    \fill[orange] (\x,\y) circle (2.4pt);
  \node at (4,1.98) {pond};
\end{tikzpicture}
```

The **even–odd rule** turns containment into a count. Cast a horizontal ray east from the observation. Count the edges it crosses across all rings. An odd count puts the observation inside. The oak crosses three edges and the buoy crosses two. Horizontal edges contribute nothing. At a vertex, the test includes the lower endpoint of each edge and excludes the upper one.

```mtron_pre
*park.geo:crossings(*oak)
*park.geo:crossings(*buoy)
*oak.geo:inside(*park)
*buoy.geo:inside(*park).count()
*park.has(*oak).count()
```

`geo:inside()` keeps the observation. `has()` keeps the container. Both filters emit nothing when the test fails, so `count()` makes a miss visible as zero.

For a collection of observations, first discard points outside the envelope. Only the survivors need the ring test. The buoy demonstrates why the second step matters.

```mtron_pre
*park.as(geo:bbox2d::T)
*buoy.geo:inside(*park.as(geo:bbox2d::T)).count()
*buoy.geo:inside(*park.as(geo:bbox2d::T)).geo:inside(*park).count()
```

### How much land is there?

```mtron_pre
*park.geo:area()
*park.geo:length()
*park.as(geo:point::T)
```

```tikcd alt="The shell has area 24 and center S at (3,2). Removing the pond of area 4 centered at H (4,2) shifts the land centroid G west to (2.8,2)."
\begin{tikzpicture}[>=stealth,font=\small,x=1.25cm,y=0.94cm]
  \fill[even odd rule,cyan,opacity=.12] (0,0) rectangle (6,4) (3,1) rectangle (5,3);
  \draw[thick] (0,0) rectangle (6,4);
  \draw[thick,cyan!65!white] (3,1) rectangle (5,3);
  \draw[densely dashed] (0,2) -- (6,2);
  \node at (1.14,3.47) {shell $6\times4$};
  \node at (4,1.38) {pond $2\times2$};
  \fill (3,2) circle (1.5pt) (4,2) circle (1.5pt);
  \fill[orange] (2.8,2) circle (2pt);
  \draw[->] (2.84,2.95) node[above] {$S=(3,2)$} -- (2.96,2.08);
  \draw[->] (4.7,2.95) node[above] {$H=(4,2)$} -- (4.06,2.08);
  \draw[->,orange,thick] (1.7,1.08) node[below] {$G=(2.8,2)$} -- (2.74,1.94);
\end{tikzpicture}
```

The **shoelace formula** walks adjacent vertices around a ring. Each edge contributes $x_i y_{i+1}-x_{i+1}y_i$. Close the ring by setting $(x_n,y_n)=(x_0,y_0)$. Half the absolute sum gives the ring's area.

$$
A_{\mathrm{ring}}=\frac{1}{2}\left|\sum_{i=0}^{n-1}(x_i y_{i+1}-x_{i+1}y_i)\right|.
$$

Subtract the pond from the shell to get $6\times4-2\times2=20$ square grid units. The module scales longitude by the cosine of the mean latitude of the stored positions and converts degrees to meters. Here `geo:area()` returns about **24.73 million square meters**.

For a fence around both the park and the pond, **add** their perimeters. The shell takes 20 grid units of fence and the pond takes 8. `geo:length()` measures both boundaries, about **31.13 km** in all.

The **centroid** uses the same subtraction, weighting each center by its area. The pond lies east of the shell's center, so removing it moves the land's center west. Call the shell's center $S$, the pond's center $H$ and the land's center $G$. In grid units,

$$
x_G=\frac{A_{\mathrm{shell}}x_S-A_{\mathrm{pond}}x_H}{A_{\mathrm{shell}}-A_{\mathrm{pond}}}
=\frac{24\times 3-4\times 4}{24-4}=2.8.
$$

Both centers have the same latitude. Back in degrees, the result is approximately `geo:point::[0.028,0.02]`.

A centroid can fall in a hole or outside a concave polygon. Before using it as a meeting place, check it.

```mtron_pre
*park.as(geo:point::T).geo:inside(*park)
```

## Exchanging geometries and observations

### A path or a set of stops?

Export the trail as a GeoJSON LineString or as Well-Known Text (WKT). Then export the same positions as separate stops.

```mtron_pre
*trail.as(json::T)
*trail.geo:wkt()
*trail.geo:coordinates().geo:geojson()
'POINT (0.01 0.015)'.as(geo:point::T)
'{"type":"Point","coordinates":[0.01,0.015]}'.as(geo:point::T)
```

The LineString connects consecutive points. The MultiPoint makes no claim about travel between them. To read a collection, `geo:read_geojson()` emits its members as a stream.

| Value passed to `geo:geojson()` | GeoJSON document | Member field |
| --- | --- | --- |
| A point, line or polygon | Point, LineString or Polygon | `coordinates` |
| A list of points, lines or polygons of one kind | MultiPoint, MultiLineString or MultiPolygon | `coordinates` |
| A list of mixed geometries | GeometryCollection | `geometries` |
| A record with a geometry at a `geo:` fiber | Feature | `geometry` and `properties` |
| A list of feature records | FeatureCollection | `features` |

### Keep the observation or extract its location

```mtron_pre
[geo:location=>geo:point::[0.01,0.015],name=>'Old oak']@observation
*observation.geo:geojson()
*observation.geo:geojson().geo:read_geojson().rshift(name)
*observation.geo:geojson().as(geo:geometry::T)
```

The record becomes a Feature. Reading it back recovers `'Old oak'` from its properties. The last expression extracts just the point. A Feature's `id` and `bbox` stay at the top level. Only geometry under a `geo:` key supplies the location.

To recover the stops in order, collect the stream back into a list.

```mtron_pre
*trail.geo:coordinates().geo:geojson().geo:read_geojson().>-[]
```

A typed record can expose the same fiber. The filter below returns the observation's point when it falls on land.

```mtron_pre
sighting -> rec[geo:location]::T[?[name=>str::T]]@sighting
sighting::[name=>'Old oak',geo:location=>geo:point::[0.01,0.015]]@tree
*tree.geo:inside(*park)
*tree>>geo:location
```

## Types and construction

A point literal requires two or three reals. A line needs at least one point and a polygon needs at least one line. Use `as()` to convert a list of numbers when the source supplies integers.

```mtron_pre
[1,2].as(geo:point::T)
geo:point::[1.0,2.0,15.0]
```

| Type | Shape |
| --- | --- |
| `geo:geometry` | `lst::T` — the nominal base of every geometry; declares no poly |
| `geo:bbox` | `lst::T` — the nominal base of an envelope; declares no poly |
| `geo:point` | `geometry::T[?[real::T,real::T,real{?}::T]]` — `[λ, φ]` or `[λ, φ, h]` |
| `geo:line` | `geometry::T[?[point{+}::T]]` — an ordered list of points |
| `geo:polygon` | `geometry::T[?[line{+}::T]]` — a shell line followed by zero or more hole lines |
| `geo:bbox2d` | `bbox::T[?[real::T,real::T,real::T,real::T]]` — `[λmin, φmin, λmax, φmax]` |
| `geo:bbox3d` | `bbox::T[?[real::T,real::T,real::T,real::T,real::T,real::T]]` — `[λmin, φmin, hmin, λmax, φmax, hmax]` |

## Measurement limits

- Distances and lengths use a sphere and ignore altitude. A point inside a polygon has distance zero to it. For disjoint geometries the module compares stored vertices. A nearby point halfway along an edge can be much closer to the edge than to either endpoint.
- A line matches its stored vertices. For a line or polygon inside another shape, the filter checks the stored positions. A segment can cross a hole even when both endpoints pass.
- Area uses a local planar approximation. Keep the region small and split shapes that cross the antimeridian before measuring them.
- The module closes polygon rings for measurement. Repeat the first point explicitly when writing a closed GeoJSON ring. The writer preserves the supplied positions.

## Maintaining this guide

Keep the worked session alongside the module tests so the examples follow the public instructions. To inspect the generated declaration reference, point `mdoc` at a separate output directory. To refresh this HTML edition, set the output directory to `<fs:lib/phaseshift/geo/doc/>`.

```mtron
mdoc::[module=><fs:lib/phaseshift/geo/geo.instset.mtron>,output=><fs:/tmp/geo-reference/>].run()
```
