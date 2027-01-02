---
name: math instruction set
description: numeric constants, dates, units on scales (time, data size, length, temperature), and currency.
---

# math instruction set (`/m/math`)

The math instset provides numeric constants, unit-of-measurement types on scales, and datetime handling. All types are registered
under `/m/math/+` and available via the standard type resolution system.

**************************************************************************

## types

| vid              | tid              | description                              |
|------------------|------------------|------------------------------------------|
| `datetime::T`    | `uri::T`         | calendar datetime URI                    |
| **time**         |                  |                                          |
| `time::T`        | `real::T`        | time unit base                           |
| `nanos::T`       | `time::T`        | nanosecond unit                          |
| `micros::T`      | `time::T`        | microsecond unit                         |
| `millis::T`      | `time::T`        | millisecond unit                         |
| `second::T`      | `time::T`        | second unit (1000 millis)                |
| `minute::T`      | `time::T`        | minute unit (60 seconds)                 |
| `hour::T`        | `time::T`        | hour unit (60 minutes)                   |
| `day::T`         | `time::T`        | day unit (24 hours)                      |
| **data size**    |                  |                                          |
| `datasize::T`    | `real::T`        | data size base                           |
| `bB::T`          | `datasize::T`    | byte unit                                |
| `kB::T`          | `datasize::T`    | kilobyte (1024 bytes)                    |
| `mB::T`          | `datasize::T`    | megabyte (1024 kB)                       |
| `gB::T`          | `datasize::T`    | gigabyte (1024 mB)                       |
| `tB::T`          | `datasize::T`    | terabyte (1024 gB)                       |
| `pB::T`          | `datasize::T`    | petabyte (1024 tB)                       |
| **currency**     |                  |                                          |
| `currency::T`    | `real::T`        | currency base                            |
| `usd::T`         | `currency::T`    | united states currency                   |
| `euro::T`        | `currency::T`    | european union currency                  |
| **length**       |                  |                                          |
| `length::T`      | `real::T`        | length base                              |
| `metric::T`      | `length::T`      | metric length base                       |
| `mm::T`          | `metric::T`      | millimeter unit                          |
| `cm::T`          | `metric::T`      | centimeter (10 mm)                       |
| `dm::T`          | `metric::T`      | decimeter (10 cm)                        |
| `meter::T`       | `metric::T`      | meter (100 cm)                           |
| `km::T`          | `metric::T`      | kilometer (1000 m)                       |
| `imperial::T`    | `length::T`      | imperial length base                     |
| `inch::T`        | `imperial::T`    | inch (25.4 mm)                           |
| `foot::T`        | `imperial::T`    | foot (12 inches)                         |
| `yard::T`        | `imperial::T`    | yard (3 feet)                            |
| `mile::T`        | `imperial::T`    | mile (1760 yards)                        |
| **temperature**  |                  |                                          |
| `temperature::T` | `real::T`        | temperature base                         |
| `kelvin::T`      | `temperature::T` | kelvin, from absolute zero               |
| `celsius::T`     | `temperature::T` | degree celsius (a kelvin, 0 at 273.15 K) |
| `fahrenheit::T`  | `temperature::T` | degree fahrenheit (5/9 of a kelvin)      |

### scales

The units of a quantity convert through a **scale**. Each unit declares its step on its scale in its `?decq`: its
`factor`, the base units one of it holds, and, for a unit whose zero is not the scale's, its `offset`, how far its zero
lies above the scale's zero in its own steps. A value goes to the base by $b = (v + \mathit{offset}) \cdot
\mathit{factor}$ and comes back by $v = b / \mathit{factor} - \mathit{offset}$.

| scale         | base                | units, by factor                                                                            |
|---------------|---------------------|---------------------------------------------------------------------------------------------|
| `time`        | the nanosecond      | `micros` $10^3$, `millis` $10^6$, `second` $10^9$, `minute` $6 \cdot 10^{10}$, `hour` $3.6 \cdot 10^{12}$, `day` $8.64 \cdot 10^{13}$ |
| `datasize`    | the byte            | `kB` $2^{10}$, `mB` $2^{20}$, `gB` $2^{30}$, `tB` $2^{40}$, `pB` $2^{50}$                    |
| `length`      | the micrometer      | `mm` $10^3$, `cm` $10^4$, `dm` $10^5$, `meter` $10^6$, `km` $10^9$, `inch` 25400, `foot` 304800, `yard` 914400, `mile` 1609344000 |
| `temperature` | a ninth of a kelvin | `kelvin` 9, `celsius` 9 (offset 273.15), `fahrenheit` 5 (offset 459.67)                    |

Every factor is whole and the arithmetic is decimal, so a conversion is rounded once, from a 34-digit quotient, and a
quotient that terminates is exact:

```mtron
mtron> */m/math/time/millis?decq.>>scale
==>[/m/math/time=>[factor=>1000000.0]]
mtron> celsius::100.0.as(fahrenheit::T)
==>fahrenheit::212.0
mtron> foot::1.0.as(meter::T)
==>meter::0.3048
```
A cast, a construction and a retag measure a value of another unit of the scale in the target's unit. An operand is
measured alike, in the lhs's unit, so `eq`, `gt` and their kin, `plus` and `minus` meet in one unit, as the values of
`order()` do (on an interval scale, arithmetic does not mix two units: see *temperature::T*). A bare real is labeled,
and a value of another scale is refused, and so is a value of a type that is no unit, a currency or a time in no unit,
whichever side it is on:

<div hidden class="expected-failure-12 expected-failure-14"></div>

```mtron
mtron> hour::1.5.as(minute::T)
==>minute::90.0
mtron> hour::26.0.gt(minute::90.0)
==>true
mtron> millis::1500.0 + second::1.0
==>millis::2500.0
mtron> 30000.0.as(minute::T)                      [-- a bare real is labeled, not converted --]
==>minute::30000.0
mtron> hour::1.0.eq(meter::1.0)                   [-- a time is no length --]
==>false
mtron> hour::1.0.as(meter::T)
==>fail::[inst apply failure: hour::1.0 is no metric::T@meter: [/m/math/time] and [/m/math/length] share no scale (at /m/inst/as[/m/math/metric/meter]@1)]
mtron> hour::1.0 + usd::5.0
==>fail::[hour::1.0 and usd::5.0 never meet: only one measures in a unit]
```
#### normalize

`normalize()` returns a quantity in the largest of its unit's siblings, the units of its scale that refine what its unit
refines, that measures it at 2 or more, else in the smallest. A quantity normalizes to one value whatever unit it is
written in: 90 minutes and an hour and a half are both `minute::90.0`. A zero, a value in no unit and a temperature are
as they are.

```mtron
mtron> hour::0.0244.normalize()
==>second::87.84
mtron> millis::87840.0.normalize()
==>second::87.84
mtron> hour::1.5.normalize()
==>minute::90.0
mtron> km::1.5.normalize()
==>meter::1500.0
mtron> inch::30.0.normalize()                     [-- among the imperial units --]
==>foot::2.5
mtron> celsius::25.0.normalize()
==>celsius::25.0
```
### datetime::T (`/m/math/datetime`)

#### structure

`datetime::T` is a `uri::T` refinement with this layout:

```mtron
//yyyy.MM:dd/HH/mm/ss/SSS?tz=±HHmm
```

| component | uri field       | range   | description     |
|-----------|-----------------|---------|-----------------|
| year      | host (pre-`.`)  | 0000+   | calendar year   |
| month     | host (post-`.`) | 01–12   | month           |
| day       | port            | 01–31   | day of month    |
| hour      | path[-4]        | 00–23   | hour            |
| minute    | path[-3]        | 00–59   | minute          |
| second    | path[-2]        | 00–59   | second          |
| millis    | path[-1]        | 000–999 | millisecond     |
| tz        | q `tz`          | ±HHMM   | timezone offset |

#### construction

```mtron
mtron> datetime_now()
==>datetime::<//2027.01:2/06/58/35/520?tz=-0700>
mtron> [host=><2024.12>,port=>25,path=>[<>,<09>,<00>,<00>,<000>],
        c=>[min=>1,max=>1],q=>[tz=>'-0500']].as(uri::T).as(datetime::T)
==>datetime::<//2024.12:25/09/00/00/000?tz=-0500>
mtron> <//2024.12:25/09/00/00/000?tz=-0500>.as(datetime::T)
==>datetime::<//2024.12:25/09/00/00/000?tz=-0500>
```
#### typed vs bare uris

Bare URIs like `<//2024.12:25/...>` work with standard URI operations (`>>host`, `>>port`, `>>path`). The datetime
vocabulary (`year`, `month`, `day`, etc.) only works on explicitly typed datetimes:

```mtron
mtron> <//2024.12:25/09/00/00/000?tz=-0500>.as(rec::T)>>host
==><2024.12>
mtron> <//2024.12:25/09/00/00/000?tz=-0500>.as(rec::T)>>port
==>25
mtron> datetime::<//2024.12:25/09/00/00/000?tz=-0500>>>year
==>2024
mtron> datetime::<//2024.12:25/09/00/00/000?tz=-0500>>>month
==>12
mtron> datetime::<//2024.12:25/09/00/00/000?tz=-0500>>>day
==>25
mtron> datetime::<//2024.12:25/09/00/00/000?tz=-0500>>>tz
==>'-0500'
```
#### vocabulary keys

Named `>>` projections for typed datetimes:

| key      | value type | source             |
|----------|------------|--------------------|
| `year`   | `int::T`   | host.split(".")[0] |
| `month`  | `int::T`   | host.split(".")[1] |
| `day`    | `int::T`   | port               |
| `hour`   | `int::T`   | path[-4]           |
| `minute` | `int::T`   | path[-3]           |
| `second` | `int::T`   | path[-2]           |
| `millis` | `int::T`   | path[-1]           |
| `tz`     | `str::T`   | q("tz")            |

Non-vocabulary keys fall through to standard URI projections.

```mtron
mtron> datetime::<//2024.12:25/09/00/00/000?tz=-0500>>>{year,month,day}
==>2024
==>12
==>25
mtron> datetime::<//2024.12:25/09/00/00/000?tz=-0500>.as(rec::T)>>host
==><2024.12>
```
#### order

A datetime is ordered by its instant. Its `?decq` declares a `poset` whose `order` projection is `as(int::T)`, the
epoch millis, so `gt`/`gte`/`lt`/`lte` compare instants, and `order()`, `kmerge()`, `sup()` and `inf()` sort by them.
The 10th follows the 9th, although as text it sorts first (the day is the unpadded port), and two zones compare as the
instants they name. Two spellings of one instant tie: each is `gte` and `lte` the other, neither is `gt` or `lt` it,
`eq` still tells them apart, and a sort puts them in the order of their written form. A datetime and an int share no
order, though a datetime's projection answers an int, so a bag holding both cannot be sorted.

#### predicate validation

The `datetime::T` predicate ensures base uri has:

- no scheme (or empty)
- host matches `\d{4}\.\d{2}` with month 01–12
- port in 1–31
- path has ≥4 integer segments with valid hour (0–23), minute (0–59), second (0–59)
- query contains `tz` key

```mtron
mtron> <//2024.13:25/09/00/00/000?tz=-0500>.?datetime::T [-- month 13 (bad)   --]
mtron> <//2024.12:25/09/60/00/000?tz=-0500>.?datetime::T [-- second 60 (bad)  --]
mtron> <//2024.12:25/09/00/00>.?datetime::T              [-- missing tz (bad) --]
```
#### mutating and filtering

All standard uri operations apply: `==` (select), `?` (is), plus `>>=` (rec update) after `.as(rec::T)`.

```mtron
mtron> <//2024.12:25/09/00/00/000?tz=-0500>.as(rec::T)==[port=>31]>>port
==>31
mtron> <//2024.12:25/09/00/00/000?tz=-0500>.as(rec::T)?[port=>25]
==>[host=><2024.12>,
    port=>25,
    authority=><2024.12:25>,
    path=>[<>,<09>,<00>,<00>,<000>],
    c=>[min=>1,max=>1],
    q=>[tz=>'-0500']]
mtron> <//2024.12:25/09/00/00/000?tz=-0500>.as(rec::T)?[port=>26]
mtron> <//2024.12:25/09/00/00/000?tz=-0500>.as(rec::T)>>=[q=>[tz=>'+0000']]>>q>>tz
==>'+0000'
```
### time::T (`/m/math/time`)

`time::T` is a `real::T` refinement. Its units (`nanos::T` … `day::T`) are on the time scale (see *scales*), so a
conversion via `.as()` measures the same duration in another unit.

#### conversion

```mtron
mtron> nanos::1000.0.as(micros::T)
==>micros::1.0
mtron> micros::1000.0.as(millis::T)
==>millis::1.0
mtron> millis::1000.0.as(second::T)
==>second::1.0
mtron> second::60.0.as(minute::T)
==>minute::1.0
mtron> minute::60.0.as(hour::T)
==>hour::1.0
mtron> hour::24.0.as(day::T)
==>day::1.0
mtron> micros::1.0.as(nanos::T)
==>nanos::1000.0
mtron> millis::1.0.as(micros::T)
==>micros::1000.0
mtron> second::1.0.as(millis::T)
==>millis::1000.0
mtron> minute::1.0.as(second::T)
==>second::60.0
mtron> hour::1.0.as(minute::T)
==>minute::60.0
mtron> day::1.0.as(hour::T)
==>hour::24.0
mtron> nanos::3600000000000.0.as(hour::T)
==>hour::1.0
mtron> micros::3600000000.0.as(hour::T)
==>hour::1.0
mtron> millis::3600000.0.as(hour::T)
==>hour::1.0
mtron> millis::86400000.0.as(day::T)
==>day::1.0
mtron> hour::36.0.as(day::T)
==>day::1.5
mtron> second::90.0.as(minute::T)
==>minute::1.5
mtron> day::1.5.as(hour::T)
==>hour::36.0
mtron> nanos::5400000000000.0.as(hour::T)
==>hour::1.5
mtron> micros::1500000.0.as(second::T)
==>second::1.5
mtron> hour::0.5.as(nanos::T)
==>nanos::1.8E12
mtron> 30000.0.as(minute::T)
==>minute::30000.0
```
A converted value tests as its target unit:

```mtron
mtron> millis::1000.0.as(second::T).isa(second::T)
==>second::1.0
mtron> micros::1000.0.as(millis::T).isa(millis::T)
==>millis::1.0
mtron> nanos::1000000.0.as(millis::T).isa(millis::T)
==>millis::1.0
```
Time units require a real-backed value — an int-backed time is a type violation:

<div hidden class="expected-failure-2 expected-failure-5 expected-failure-8 expected-failure-11"></div>

```mtron
mtron> day::2.as(millis::T)         [-- int-backed time (bad) --]
==>fail::[error at line 1, col 1: 2 is not a time::T@day
   	while constructing: day::2]
mtron> hour::2.as(minute::T)        [-- int-backed time (bad) --]
==>fail::[error at line 1, col 1: 2 is not a time::T@hour
   	while constructing: hour::2]
mtron> nanos::2.as(millis::T)       [-- int-backed time (bad) --]
==>fail::[error at line 1, col 1: 2 is not a time::T@nanos
   	while constructing: nanos::2]
mtron> micros::2.as(millis::T)      [-- int-backed time (bad) --]
==>fail::[error at line 1, col 1: 2 is not a time::T@micros
   	while constructing: micros::2]
```
#### relational operators

`eq`, `neq`, `lt`, `gt`, `lte`, and `gte` auto-convert across units before comparing:

```mtron
mtron> nanos::1000.0.eq(micros::1.0)
==>true
mtron> micros::1000.0.eq(millis::1.0)
==>true
mtron> millis::1000.0.eq(second::1.0)
==>true
mtron> second::60.0.eq(minute::1.0)
==>true
mtron> minute::60.0.eq(hour::1.0)
==>true
mtron> day::1.0.eq(hour::24.0)
==>true
mtron> nanos::500000.0.lt(millis::1.0)
==>true
mtron> micros::500.0.lt(millis::1.0)
==>true
mtron> second::60.0.gt(millis::500.0)
==>true
mtron> hour::12.0.lt(day::1.0)
==>true
mtron> minute::60.0.lte(hour::1.0)
==>true
mtron> minute::60.0.gte(hour::1.0)
==>true
```
#### normalize

`normalize()` returns a duration in the largest time unit that measures it at 2 or more (see *scales*):

```mtron
mtron> nanos::1999.0.normalize()
==>nanos::1999.0
mtron> micros::1999.0.normalize()
==>micros::1999.0
mtron> millis::1500.0.normalize()
==>millis::1500.0
mtron> hour::1.5.normalize()
==>minute::90.0
mtron> nanos::2000.0.normalize()
==>micros::2.0
mtron> micros::2000.0.normalize()
==>millis::2.0
mtron> millis::9000.0.normalize()
==>second::9.0
mtron> minute::150.0.normalize()
==>hour::2.5
mtron> hour::72.0.normalize()
==>day::3.0
```
### datasize::T (`/m/math/datasize`)

`datasize::T` is a `real::T` refinement. Its units (`bB::T` … `pB::T`) are on the data size scale at a 1024 (binary)
base (see *scales*), so a conversion via `.as()` measures the same size in another unit.

#### conversion

```mtron
mtron> bB::1024.0.as(kB::T)
==>kB::1.0
mtron> kB::1024.0.as(mB::T)
==>mB::1.0
mtron> mB::1024.0.as(gB::T)
==>gB::1.0
mtron> gB::1024.0.as(tB::T)
==>tB::1.0
mtron> tB::1024.0.as(pB::T)
==>pB::1.0
mtron> kB::1.0.as(bB::T)
==>bB::1024.0
mtron> mB::1.0.as(kB::T)
==>kB::1024.0
mtron> gB::1.0.as(mB::T)
==>mB::1024.0
mtron> tB::1.0.as(gB::T)
==>gB::1024.0
mtron> pB::1.0.as(tB::T)
==>tB::1024.0
mtron> bB::1073741824.0.as(gB::T)
==>gB::1.0
mtron> bB::1125899906842624.0.as(pB::T)
==>pB::1.0
mtron> kB::1099511627776.0.as(pB::T)
==>pB::1.0
mtron> kB::2048.0.as(mB::T)
==>mB::2.0
mtron> mB::2.0.as(kB::T)
==>kB::2048.0
mtron> 1024.0.as(kB::T)
==>kB::1024.0
```
A converted value tests as its target unit:

```mtron
mtron> bB::1024.0.as(kB::T).isa(kB::T)
==>kB::1.0
```
#### relational operators

```mtron
mtron> bB::1024.0.eq(kB::1.0)
==>true
mtron> bB::1048576.0.eq(mB::1.0)
==>true
mtron> gB::1024.0.eq(tB::1.0)
==>true
mtron> tB::1024.0.eq(pB::1.0)
==>true
mtron> kB::1024.0.lte(mB::1.0)
==>true
mtron> kB::1024.0.gte(mB::1.0)
==>true
mtron> bB::1000.0.lt(kB::1.0)
==>true
mtron> mB::0.5.gt(kB::500.0)
==>true
```
#### normalize

`normalize()` returns a size in the largest data unit that measures it at 2 or more (see *scales*):

```mtron
mtron> bB::1500.0.normalize()
==>bB::1500.0
mtron> kB::1000.0.normalize()
==>kB::1000.0
mtron> kB::1.5.normalize()
==>bB::1536.0
mtron> bB::1048576.0.normalize()
==>kB::1024.0
mtron> kB::2048.0.normalize()
==>mB::2.0
mtron> tB::2048.0.normalize()
==>pB::2.0
```
### length::T (`/m/math/length`)

`length::T` is a `real::T` refinement, and `metric::T` and `imperial::T` refine it. Their units are all on the length
scale (see *scales*), so a metric length converts to an imperial one as it converts to another metric one, through the
inch's 25.4 millimeters. `normalize()` keeps a length in its system: a unit's siblings refine what it refines.

```mtron
mtron> mm::5.0.isa(length::T)
==>mm::5.0
mtron> mile::1.0.isa(length::T)
==>mile::1.0
mtron> foot::1.0.eq(meter::0.3048)
==>true
```
### metric::T (`/m/math/metric`)

`metric::T` is a `length::T` refinement. Its units (`mm::T` … `km::T`) are at decimal ratios, and a conversion via
`.as()` measures the same length in another unit.

#### conversion

```mtron
mtron> mm::1000.0.as(meter::T)
==>meter::1.0
mtron> cm::100.0.as(meter::T)
==>meter::1.0
mtron> dm::10.0.as(meter::T)
==>meter::1.0
mtron> meter::1.0.as(cm::T)
==>cm::100.0
mtron> km::1.0.as(meter::T)
==>meter::1000.0
mtron> mm::1500000.0.as(km::T)
==>km::1.5
mtron> km::0.5.as(cm::T)
==>cm::50000.0
mtron> meter::1.0.as(inch::T)
==>inch::39.3700
mtron> mm::127.0.as(inch::T)
==>inch::5.0
mtron> km::1.0.as(mile::T)
==>mile::0.6213
mtron> inch::1.0.as(cm::T)
==>cm::2.54
mtron> yard::1.0.as(meter::T)
==>meter::0.9144
mtron> mile::1.0.as(km::T)
==>km::1.6093
mtron> 5.0.as(meter::T)
==>meter::5.0
```
A converted value tests as its target unit:

```mtron
mtron> mm::1000.0.as(meter::T).isa(meter::T)
==>meter::1.0
```
#### relational operators

```mtron
mtron> mm::1000.0.eq(meter::1.0)
==>true
mtron> cm::100.0.eq(meter::1.0)
==>true
mtron> km::1.0.eq(mm::1000000.0)
==>true
```
#### normalize

`normalize()` returns a length in the largest metric unit that measures it at 2 or more (see *scales*):

```mtron
mtron> mm::19.0.normalize()
==>mm::19.0
mtron> km::1.5.normalize()
==>meter::1500.0
mtron> mm::150.0.normalize()
==>cm::15.0
mtron> cm::25.0.normalize()
==>dm::2.5
mtron> dm::25.0.normalize()
==>meter::2.5
mtron> meter::2500.0.normalize()
==>km::2.5
```
### imperial::T (`/m/math/imperial`)

`imperial::T` is a `length::T` refinement. Its units (`inch::T` … `mile::T`) are at exact ratios, and a conversion
via `.as()` measures the same length in another unit.

#### conversion

```mtron
mtron> inch::12.0.as(foot::T)
==>foot::1.0
mtron> foot::3.0.as(yard::T)
==>yard::1.0
mtron> yard::1760.0.as(mile::T)
==>mile::1.0
mtron> foot::1.0.as(inch::T)
==>inch::12.0
mtron> yard::1.0.as(foot::T)
==>foot::3.0
mtron> mile::1.0.as(yard::T)
==>yard::1760.0
mtron> inch::18.0.as(foot::T)
==>foot::1.5
mtron> yard::2200.0.as(mile::T)
==>mile::1.25
mtron> mile::1.5.as(inch::T)
==>inch::95040.0
mtron> inch::1.0.as(mm::T)
==>mm::25.4
mtron> foot::1.0.as(meter::T)
==>meter::0.3048
mtron> mile::1.0.as(km::T)
==>km::1.6093
mtron> 5.0.as(foot::T)
==>foot::5.0
```
A converted value tests as its target unit:

```mtron
mtron> inch::12.0.as(foot::T).isa(foot::T)
==>foot::1.0
```
#### relational operators

```mtron
mtron> inch::12.0.eq(foot::1.0)
==>true
mtron> yard::1.0.eq(foot::3.0)
==>true
mtron> mile::1.0.eq(yard::1760.0)
==>true
```
#### normalize

`normalize()` returns a length in the largest imperial unit that measures it at 2 or more (see *scales*):

```mtron
mtron> inch::23.0.normalize()
==>inch::23.0
mtron> mile::1.5.normalize()
==>yard::2640.0
mtron> inch::48.0.normalize()
==>foot::4.0
mtron> foot::15.0.normalize()
==>yard::5.0
mtron> yard::7200.0.normalize()
==>mile::4.0909
```
### temperature::T (`/m/math/temperature`)

`temperature::T` is a `real::T` refinement, and its units are on an interval scale: `kelvin::T`, `celsius::T` and
`fahrenheit::T` differ in their zeros as well as their sizes, so a temperature converts by both. None is below
absolute zero, and `normalize()` leaves a temperature as it is. On an interval scale only differences add, and a value
carries no mark of being one, so `plus` and `minus` do not mix two units: state both in one unit first. A bare real is
a number of degrees of the unit it meets.

<div hidden class="expected-failure-16 expected-failure-18 expected-failure-21"></div>

```mtron
mtron> celsius::100.0.as(fahrenheit::T)
==>fahrenheit::212.0
mtron> fahrenheit::98.6.as(celsius::T)
==>celsius::37.0
mtron> kelvin::0.0.as(celsius::T)
==>celsius::-273.15
mtron> celsius::37.0.eq(fahrenheit::98.6)
==>true
mtron> {kelvin::200.0,celsius::-100.0,fahrenheit::-100.0}.order()
==>[celsius::-100.0,
    fahrenheit::-100.0,
    kelvin::200.0]
mtron> celsius::20.0 + 10.0
==>celsius::30.0
mtron> celsius::20.0 + kelvin::10.0       [-- two units of an interval scale do not mix --]
==>fail::[celsius::20.0 and kelvin::10.0 are two units of an interval scale, which arithmetic does not mix: state both in one unit]
mtron> kelvin::-1.0                       [-- below absolute zero --]
==>fail::[error at line 1, col 1: -1.0 is not a temperature::T[/m/inst/is(/m/inst/gte(0.0))]@kelvin
   	while constructing: kelvin::-1.0]
mtron> celsius::-273.16                   [-- below absolute zero --]
==>fail::[error at line 1, col 1: -273.16 is not a temperature::T[/m/inst/is(/m/inst/gte(-273.15))]@celsius
   	while constructing: celsius::-273.16]
```
### declaring a unit

A unit is declared beside its type, in Java by `TypeBuilder.scale(scale, factor)` (or `scale(scale, factor, offset)`)
and in mtron by a `?decq` write whose `scale` facet names the scale and the unit's step on it. A unit measures reals,
and is declared at an absolute address, as a frame returns a relative name's binding for its `?decq`. A unit declared
in mtron converts and normalizes as the units above do, and its `?decq` reads its scale beside the algebra it inherits
from its path (see *inheritance* in the [type system](type-system-mtron.md)):

```mtron
mtron> /m/math/time::T@/farm/week
mtron> /farm/week?decq -> decs::[obj=>/farm/week::T,scale=>[/m/math/time=>[factor=>604800000000000.0]]]
==>decs::[obj=>/farm/week::T,
          scale=>[/m/math/time=>[factor=>6.048E14]]]
mtron> day::14.0.as(/farm/week::T)
==>/farm/week::2.0
mtron> day::21.0.normalize()
==>/farm/week::3.0
mtron> */farm/week?decq.>>obj                     [-- real::T: the algebra it computes by is real's --]
==>real::T
```
**************************************************************************

## instructions

| instruction            | signature           | description                                     |
|------------------------|---------------------|-------------------------------------------------|
| `datetime_now()`       | `# → datetime::T`   | current system datetime                         |
| `normalize`            | `real::T → real::T` | a quantity in its most readable unit (*scales*) |
| `cos`, `sin`, `tan`    | `real::T → real::T` | trig functions                                  |
| `sqrt`, `pow`, `log`   | `real::T → real::T` | math functions                                  |
| `abs`, `ceil`, `floor` | `real::T → real::T` | rounding functions                              |

**************************************************************************

## constants

| constant | value             |
|----------|-------------------|
| `pi`     | 3.141592653589793 |
| `e`      | 2.718281828459045 |