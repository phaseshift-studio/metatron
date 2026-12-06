---
name: math instruction set
description: numeric constants, dates, time, distance, space, and currency.
---

# math instruction set (`/m/math`)

The math instset provides numeric constants, unit-of-measurement types, and datetime handling. All types are registered
under `/m/math/+` and available via the standard type resolution system.

**************************************************************************

## types

| vid           | tid           | description               |
|---------------|---------------|---------------------------|
| `datetime::T` | `uri::T`      | calendar datetime URI     |
| **time**      |               |                           |
| `time::T`     | `real::T`     | time unit base            |
| `nanos::T`    | `time::T`     | nanosecond unit           |
| `micros::T`   | `time::T`     | microsecond unit          |
| `millis::T`   | `time::T`     | millisecond unit          |
| `second::T`   | `time::T`     | second unit (1000 millis) |
| `minute::T`   | `time::T`     | minute unit (60 seconds)  |
| `hour::T`     | `time::T`     | hour unit (60 minutes)    |
| `day::T`      | `time::T`     | day unit (24 hours)       |
| **data size** |               |                           |
| `datasize::T` | `real::T`     | data size base            |
| `bB::T`       | `datasize::T` | byte unit                 |
| `kB::T`       | `datasize::T` | kilobyte (1024 bytes)     |
| `mB::T`       | `datasize::T` | megabyte (1024 kB)        |
| `gB::T`       | `datasize::T` | gigabyte (1024 mB)        |
| `tB::T`       | `datasize::T` | terabyte (1024 gB)        |
| `pB::T`       | `datasize::T` | petabyte (1024 tB)        |
| **currency**  |               |                           |
| `currency::T` | `real::T`     | currency base             |
| `usd::T`      | `currency::T` | united states currency    |
| `euro::T`     | `currency::T` | european union currency   |
| **metric**    |               |                           |
| `metric::T`   | `real::T`     | metric distance base      |
| `mm::T`       | `metric::T`   | millimeter unit           |
| `cm::T`       | `metric::T`   | centimeter (10 mm)        |
| `dm::T`       | `metric::T`   | decimeter (10 cm)         |
| `meter::T`    | `metric::T`   | meter (100 cm)            |
| `km::T`       | `metric::T`   | kilometer (1000 m)        |
| **imperial**  |               |                           |
| `imperial::T` | `real::T`     | imperial distance base    |
| `inch::T`     | `imperial::T` | inch (25.4 mm)            |
| `foot::T`     | `imperial::T` | foot (12 inches)          |
| `yard::T`     | `imperial::T` | yard (3 feet)             |
| `mile::T`     | `imperial::T` | mile (1760 yards)         |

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
mtron> datetime::<//2024.12:25/09/00/00/000?tz=-0500>>>month
mtron> datetime::<//2024.12:25/09/00/00/000?tz=-0500>>>day
mtron> datetime::<//2024.12:25/09/00/00/000?tz=-0500>>>tz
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
mtron> datetime::<//2024.12:25/09/00/00/000?tz=-0500>.as(rec::T)>>host
==>fail::[inst apply failure: datetime::<//2024.12:25/09/00/00/000?tz=-0500> is not a rec::T [structural] (at /m/inst/as@1)]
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
==><//2024.13:25/09/00/00/000?tz=-0500>
mtron> <//2024.12:25/09/60/00/000?tz=-0500>.?datetime::T [-- second 60 (bad)  --]
==><//2024.12:25/09/60/00/000?tz=-0500>
mtron> <//2024.12:25/09/00/00>.?datetime::T              [-- missing tz (bad) --]
==><//2024.12:25/09/00/00>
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

`time::T` is a `real::T` refinement. The time unit types (`nanos::T` … `day::T`) convert to each other via `.as()`; a
conversion preserves the total millis, changing only the unit label.

#### conversion

```mtron
mtron> nanos::1000.0.as(micros::T)
==>fail::[inst apply failure: nanos::1000.0 is not a micros::T [nominal] (at /m/inst/as@1)]
mtron> micros::1000.0.as(millis::T)
==>fail::[inst apply failure: micros::1000.0 is not a millis::T [nominal] (at /m/inst/as@1)]
mtron> millis::1000.0.as(second::T)
==>fail::[inst apply failure: millis::1000.0 is not a second::T [nominal] (at /m/inst/as@1)]
mtron> second::60.0.as(minute::T)
==>fail::[inst apply failure: second::60.0 is not a minute::T [nominal] (at /m/inst/as@1)]
mtron> minute::60.0.as(hour::T)
==>fail::[inst apply failure: minute::60.0 is not a hour::T [nominal] (at /m/inst/as@1)]
mtron> hour::24.0.as(day::T)
==>fail::[inst apply failure: hour::24.0 is not a day::T [nominal] (at /m/inst/as@1)]
mtron> micros::1.0.as(nanos::T)
==>fail::[inst apply failure: micros::1.0 is not a nanos::T [nominal] (at /m/inst/as@1)]
mtron> millis::1.0.as(micros::T)
==>fail::[inst apply failure: millis::1.0 is not a micros::T [nominal] (at /m/inst/as@1)]
mtron> second::1.0.as(millis::T)
==>fail::[inst apply failure: second::1.0 is not a millis::T [nominal] (at /m/inst/as@1)]
mtron> minute::1.0.as(second::T)
==>fail::[inst apply failure: minute::1.0 is not a second::T [nominal] (at /m/inst/as@1)]
mtron> hour::1.0.as(minute::T)
==>fail::[inst apply failure: hour::1.0 is not a minute::T [nominal] (at /m/inst/as@1)]
mtron> day::1.0.as(hour::T)
==>fail::[inst apply failure: day::1.0 is not a hour::T [nominal] (at /m/inst/as@1)]
mtron> nanos::3600000000000.0.as(hour::T)
==>fail::[inst apply failure: nanos::3.6E12 is not a hour::T [nominal] (at /m/inst/as@1)]
mtron> micros::3600000000.0.as(hour::T)
==>fail::[inst apply failure: micros::3.6E9 is not a hour::T [nominal] (at /m/inst/as@1)]
mtron> millis::3600000.0.as(hour::T)
==>fail::[inst apply failure: millis::3600000.0 is not a hour::T [nominal] (at /m/inst/as@1)]
mtron> millis::86400000.0.as(day::T)
==>fail::[inst apply failure: millis::8.64E7 is not a day::T [nominal] (at /m/inst/as@1)]
mtron> hour::36.0.as(day::T)
==>fail::[inst apply failure: hour::36.0 is not a day::T [nominal] (at /m/inst/as@1)]
mtron> second::90.0.as(minute::T)
==>fail::[inst apply failure: second::90.0 is not a minute::T [nominal] (at /m/inst/as@1)]
mtron> day::1.5.as(hour::T)
==>fail::[inst apply failure: day::1.5 is not a hour::T [nominal] (at /m/inst/as@1)]
mtron> nanos::5400000000000.0.as(hour::T)
==>fail::[inst apply failure: nanos::5.4E12 is not a hour::T [nominal] (at /m/inst/as@1)]
mtron> micros::1500000.0.as(second::T)
==>fail::[inst apply failure: micros::1500000.0 is not a second::T [nominal] (at /m/inst/as@1)]
mtron> hour::0.5.as(nanos::T)
==>fail::[inst apply failure: hour::0.5 is not a nanos::T [nominal] (at /m/inst/as@1)]
mtron> 30000.0.as(minute::T)
==>minute::30000.0
```
A converted value tests as its target unit:

```mtron
mtron> millis::1000.0.as(second::T).isa(second::T)
==>fail::[inst apply failure: millis::1000.0 is not a second::T [nominal] (at /m/inst/as@1)]
mtron> micros::1000.0.as(millis::T).isa(millis::T)
==>fail::[inst apply failure: micros::1000.0 is not a millis::T [nominal] (at /m/inst/as@1)]
mtron> nanos::1000000.0.as(millis::T).isa(millis::T)
==>fail::[inst apply failure: nanos::1000000.0 is not a millis::T [nominal] (at /m/inst/as@1)]
```
Time units require a real-backed value — an int-backed time is a type violation:

```mtron
mtron> day::2.as(millis::T)         [-- int-backed time (bad) --]
==>fail::[inst apply failure: day::2 is not a millis::T [nominal] (at /m/inst/as@1)]
mtron> hour::2.as(minute::T)        [-- int-backed time (bad) --]
==>fail::[inst apply failure: hour::2 is not a minute::T [nominal] (at /m/inst/as@1)]
mtron> nanos::2.as(millis::T)       [-- int-backed time (bad) --]
==>fail::[inst apply failure: nanos::2 is not a millis::T [nominal] (at /m/inst/as@1)]
mtron> micros::2.as(millis::T)      [-- int-backed time (bad) --]
==>fail::[inst apply failure: micros::2 is not a millis::T [nominal] (at /m/inst/as@1)]
```
#### relational operators

`eq`, `neq`, `lt`, `gt`, `lte`, and `gte` auto-convert across units before comparing:

```mtron
mtron> nanos::1000.0.eq(micros::1.0)
==>false
mtron> micros::1000.0.eq(millis::1.0)
==>false
mtron> millis::1000.0.eq(second::1.0)
==>false
mtron> second::60.0.eq(minute::1.0)
==>false
mtron> minute::60.0.eq(hour::1.0)
==>false
mtron> day::1.0.eq(hour::24.0)
==>false
mtron> nanos::500000.0.lt(millis::1.0)
==>false
mtron> micros::500.0.lt(millis::1.0)
==>false
mtron> second::60.0.gt(millis::500.0)
==>false
mtron> hour::12.0.lt(day::1.0)
==>false
mtron> minute::60.0.lte(hour::1.0)
==>false
mtron> minute::60.0.gte(hour::1.0)
==>false
```
#### normalize

`normalize()` cascades upward while the value reaches ~2× the next larger unit, until stable:

| from   | threshold | to     |
|--------|-----------|--------|
| nanos  | ≥ 2000    | micros |
| micros | ≥ 2000    | millis |
| millis | ≥ 2000    | second |
| second | ≥ 120     | minute |
| minute | ≥ 120     | hour   |
| hour   | ≥ 48      | day    |

```mtron
mtron> nanos::1999.0.normalize()
==>fail::[unable to locate inst-f nanos::T => /m/math/inst/normalize()@<1>]
mtron> micros::1999.0.normalize()
==>fail::[unable to locate inst-f micros::T => /m/math/inst/normalize()@<1>]
mtron> millis::1500.0.normalize()
==>fail::[unable to locate inst-f millis::T => /m/math/inst/normalize()@<1>]
mtron> nanos::2000.0.normalize()
==>fail::[unable to locate inst-f nanos::T => /m/math/inst/normalize()@<1>]
mtron> micros::2000.0.normalize()
==>fail::[unable to locate inst-f micros::T => /m/math/inst/normalize()@<1>]
mtron> millis::9000.0.normalize()
==>fail::[unable to locate inst-f millis::T => /m/math/inst/normalize()@<1>]
mtron> minute::150.0.normalize()
==>fail::[unable to locate inst-f minute::T => /m/math/inst/normalize()@<1>]
mtron> hour::72.0.normalize()
==>fail::[unable to locate inst-f hour::T => /m/math/inst/normalize()@<1>]
```
### datasize::T (`/m/math/datasize`)

`datasize::T` is a `real::T` refinement. The data size unit types (`bB::T` … `pB::T`) convert to each other via `.as()`
at a 1024 (binary) base; a conversion preserves the total bytes, changing only the unit label.

#### conversion

```mtron
mtron> bB::1024.0.as(kB::T)
==>fail::[inst apply failure: bB::1024.0 is not a kB::T [nominal] (at /m/inst/as@1)]
mtron> kB::1024.0.as(mB::T)
==>fail::[inst apply failure: kB::1024.0 is not a mB::T [nominal] (at /m/inst/as@1)]
mtron> mB::1024.0.as(gB::T)
==>fail::[inst apply failure: mB::1024.0 is not a gB::T [nominal] (at /m/inst/as@1)]
mtron> gB::1024.0.as(tB::T)
==>fail::[inst apply failure: gB::1024.0 is not a tB::T [nominal] (at /m/inst/as@1)]
mtron> tB::1024.0.as(pB::T)
==>fail::[inst apply failure: tB::1024.0 is not a pB::T [nominal] (at /m/inst/as@1)]
mtron> kB::1.0.as(bB::T)
==>fail::[inst apply failure: kB::1.0 is not a bB::T [nominal] (at /m/inst/as@1)]
mtron> mB::1.0.as(kB::T)
==>fail::[inst apply failure: mB::1.0 is not a kB::T [nominal] (at /m/inst/as@1)]
mtron> gB::1.0.as(mB::T)
==>fail::[inst apply failure: gB::1.0 is not a mB::T [nominal] (at /m/inst/as@1)]
mtron> tB::1.0.as(gB::T)
==>fail::[inst apply failure: tB::1.0 is not a gB::T [nominal] (at /m/inst/as@1)]
mtron> pB::1.0.as(tB::T)
==>fail::[inst apply failure: pB::1.0 is not a tB::T [nominal] (at /m/inst/as@1)]
mtron> bB::1073741824.0.as(gB::T)
==>fail::[inst apply failure: bB::1.073741824E9 is not a gB::T [nominal] (at /m/inst/as@1)]
mtron> bB::1125899906842624.0.as(pB::T)
==>fail::[inst apply failure: bB::1.125899906842624E15 is not a pB::T [nominal] (at /m/inst/as@1)]
mtron> kB::1099511627776.0.as(pB::T)
==>fail::[inst apply failure: kB::1.099511627776E12 is not a pB::T [nominal] (at /m/inst/as@1)]
mtron> kB::2048.0.as(mB::T)
==>fail::[inst apply failure: kB::2048.0 is not a mB::T [nominal] (at /m/inst/as@1)]
mtron> mB::2.0.as(kB::T)
==>fail::[inst apply failure: mB::2.0 is not a kB::T [nominal] (at /m/inst/as@1)]
mtron> 1024.0.as(kB::T)
==>kB::1024.0
```
A converted value tests as its target unit:

```mtron
mtron> bB::1024.0.as(kB::T).isa(kB::T)
==>fail::[inst apply failure: bB::1024.0 is not a kB::T [nominal] (at /m/inst/as@1)]
```
#### relational operators

```mtron
mtron> bB::1024.0.eq(kB::1.0)
==>false
mtron> bB::1048576.0.eq(mB::1.0)
==>false
mtron> gB::1024.0.eq(tB::1.0)
==>false
mtron> tB::1024.0.eq(pB::1.0)
==>false
mtron> kB::1024.0.lte(mB::1.0)
==>false
mtron> kB::1024.0.gte(mB::1.0)
==>false
```
note: relational operators on non-exact unit conversions are a known bug (see the TODOs in `mathInstSetTest2`).

#### normalize

`normalize()` cascades upward while the value reaches ~2× the next larger unit, until stable:

| from | threshold | to |
|------|-----------|----|
| bB   | ≥ 2048    | kB |
| kB   | ≥ 2048    | mB |
| mB   | ≥ 2048    | gB |
| gB   | ≥ 2048    | tB |
| tB   | ≥ 2048    | pB |

```mtron
mtron> bB::1500.0.normalize()
==>fail::[unable to locate inst-f bB::T => /m/math/inst/normalize()@<1>]
mtron> kB::1000.0.normalize()
==>fail::[unable to locate inst-f kB::T => /m/math/inst/normalize()@<1>]
mtron> bB::1048576.0.normalize()
==>fail::[unable to locate inst-f bB::T => /m/math/inst/normalize()@<1>]
mtron> kB::2048.0.normalize()
==>fail::[unable to locate inst-f kB::T => /m/math/inst/normalize()@<1>]
mtron> tB::2048.0.normalize()
==>fail::[unable to locate inst-f tB::T => /m/math/inst/normalize()@<1>]
```
### metric::T (`/m/math/metric`)

`metric::T` is a `real::T` refinement. The metric distance unit types (`mm::T` … `km::T`) convert to each other via
`.as()` at decimal ratios (the base unit is the millimeter); a conversion preserves the total millimeters, changing
only the unit label.

#### conversion

```mtron
mtron> mm::1000.0.as(meter::T)
==>fail::[inst apply failure: mm::1000.0 is not a meter::T [nominal] (at /m/inst/as@1)]
mtron> cm::100.0.as(meter::T)
==>fail::[inst apply failure: cm::100.0 is not a meter::T [nominal] (at /m/inst/as@1)]
mtron> dm::10.0.as(meter::T)
==>fail::[inst apply failure: dm::10.0 is not a meter::T [nominal] (at /m/inst/as@1)]
mtron> meter::1.0.as(cm::T)
==>fail::[inst apply failure: meter::1.0 is not a cm::T [nominal] (at /m/inst/as@1)]
mtron> km::1.0.as(meter::T)
==>fail::[inst apply failure: km::1.0 is not a meter::T [nominal] (at /m/inst/as@1)]
mtron> mm::1500000.0.as(km::T)
==>fail::[inst apply failure: mm::1500000.0 is not a km::T [nominal] (at /m/inst/as@1)]
mtron> km::0.5.as(cm::T)
==>fail::[inst apply failure: km::0.5 is not a cm::T [nominal] (at /m/inst/as@1)]
mtron> meter::1.0.as(inch::T)
==>fail::[inst apply failure: meter::1.0 is not a inch::T [nominal] (at /m/inst/as@1)]
mtron> mm::127.0.as(inch::T)
==>fail::[inst apply failure: mm::127.0 is not a inch::T [nominal] (at /m/inst/as@1)]
mtron> km::1.0.as(mile::T)
==>fail::[inst apply failure: km::1.0 is not a mile::T [nominal] (at /m/inst/as@1)]
mtron> inch::1.0.as(cm::T)
==>fail::[inst apply failure: inch::1.0 is not a cm::T [nominal] (at /m/inst/as@1)]
mtron> yard::1.0.as(meter::T)
==>fail::[inst apply failure: yard::1.0 is not a meter::T [nominal] (at /m/inst/as@1)]
mtron> mile::1.0.as(km::T)
==>fail::[inst apply failure: mile::1.0 is not a km::T [nominal] (at /m/inst/as@1)]
mtron> 5.0.as(meter::T)
==>meter::5.0
```
A converted value tests as its target unit:

```mtron
mtron> mm::1000.0.as(meter::T).isa(meter::T)
==>fail::[inst apply failure: mm::1000.0 is not a meter::T [nominal] (at /m/inst/as@1)]
```
#### relational operators

```mtron
mtron> mm::1000.0.eq(meter::1.0)
==>false
mtron> cm::100.0.eq(meter::1.0)
==>false
mtron> km::1.0.eq(mm::1000000.0)
==>false
```
#### normalize

`normalize()` cascades upward while the value reaches ~2× the next larger unit, until stable:

| from  | threshold | to    |
|-------|-----------|-------|
| mm    | ≥ 20      | cm    |
| cm    | ≥ 20      | dm    |
| dm    | ≥ 20      | meter |
| meter | ≥ 2000    | km    |

```mtron
mtron> mm::19.0.normalize()
==>fail::[unable to locate inst-f mm::T => /m/math/inst/normalize()@<1>]
mtron> km::1.5.normalize()
==>fail::[unable to locate inst-f km::T => /m/math/inst/normalize()@<1>]
mtron> mm::150.0.normalize()
==>fail::[unable to locate inst-f mm::T => /m/math/inst/normalize()@<1>]
mtron> cm::25.0.normalize()
==>fail::[unable to locate inst-f cm::T => /m/math/inst/normalize()@<1>]
mtron> dm::25.0.normalize()
==>fail::[unable to locate inst-f dm::T => /m/math/inst/normalize()@<1>]
mtron> meter::2500.0.normalize()
==>fail::[unable to locate inst-f meter::T => /m/math/inst/normalize()@<1>]
```
### imperial::T (`/m/math/imperial`)

`imperial::T` is a `real::T` refinement. The imperial distance unit types (`inch::T` … `mile::T`) convert to each other
via `.as()` at exact ratios (the base unit is the inch); a conversion preserves the total inches, changing only the
unit label.

#### conversion

```mtron
mtron> inch::12.0.as(foot::T)
==>fail::[inst apply failure: inch::12.0 is not a foot::T [nominal] (at /m/inst/as@1)]
mtron> foot::3.0.as(yard::T)
==>fail::[inst apply failure: foot::3.0 is not a yard::T [nominal] (at /m/inst/as@1)]
mtron> yard::1760.0.as(mile::T)
==>fail::[inst apply failure: yard::1760.0 is not a mile::T [nominal] (at /m/inst/as@1)]
mtron> foot::1.0.as(inch::T)
==>fail::[inst apply failure: foot::1.0 is not a inch::T [nominal] (at /m/inst/as@1)]
mtron> yard::1.0.as(foot::T)
==>fail::[inst apply failure: yard::1.0 is not a foot::T [nominal] (at /m/inst/as@1)]
mtron> mile::1.0.as(yard::T)
==>fail::[inst apply failure: mile::1.0 is not a yard::T [nominal] (at /m/inst/as@1)]
mtron> inch::18.0.as(foot::T)
==>fail::[inst apply failure: inch::18.0 is not a foot::T [nominal] (at /m/inst/as@1)]
mtron> yard::2200.0.as(mile::T)
==>fail::[inst apply failure: yard::2200.0 is not a mile::T [nominal] (at /m/inst/as@1)]
mtron> mile::1.5.as(inch::T)
==>fail::[inst apply failure: mile::1.5 is not a inch::T [nominal] (at /m/inst/as@1)]
mtron> inch::1.0.as(mm::T)
==>fail::[inst apply failure: inch::1.0 is not a mm::T [nominal] (at /m/inst/as@1)]
mtron> foot::1.0.as(meter::T)
==>fail::[inst apply failure: foot::1.0 is not a meter::T [nominal] (at /m/inst/as@1)]
mtron> mile::1.0.as(km::T)
==>fail::[inst apply failure: mile::1.0 is not a km::T [nominal] (at /m/inst/as@1)]
mtron> 5.0.as(foot::T)
==>foot::5.0
```
A converted value tests as its target unit:

```mtron
mtron> inch::12.0.as(foot::T).isa(foot::T)
==>fail::[inst apply failure: inch::12.0 is not a foot::T [nominal] (at /m/inst/as@1)]
```
#### relational operators

```mtron
mtron> inch::12.0.eq(foot::1.0)
==>false
mtron> yard::1.0.eq(foot::3.0)
==>false
mtron> mile::1.0.eq(yard::1760.0)
==>false
```
#### normalize

`normalize()` cascades upward while the value reaches ~2× the next larger unit, until stable:

| from | threshold | to   |
|------|-----------|------|
| inch | ≥ 24      | foot |
| foot | ≥ 6       | yard |
| yard | ≥ 3520    | mile |

```mtron
mtron> inch::23.0.normalize()
==>fail::[unable to locate inst-f inch::T => /m/math/inst/normalize()@<1>]
mtron> mile::1.5.normalize()
==>fail::[unable to locate inst-f mile::T => /m/math/inst/normalize()@<1>]
mtron> inch::48.0.normalize()
==>fail::[unable to locate inst-f inch::T => /m/math/inst/normalize()@<1>]
mtron> foot::15.0.normalize()
==>fail::[unable to locate inst-f foot::T => /m/math/inst/normalize()@<1>]
mtron> yard::7200.0.normalize()
==>fail::[unable to locate inst-f yard::T => /m/math/inst/normalize()@<1>]
```
**************************************************************************

## instructions

| instruction            | signature                   | description             |
|------------------------|-----------------------------|-------------------------|
| `datetime_now()`       | `# → datetime::T`           | current system datetime |
| `normalize` (time)     | `time::T → time::T`         | auto-scale time unit    |
| `normalize` (data)     | `datasize::T → datasize::T` | auto-scale data unit    |
| `cos`, `sin`, `tan`    | `real::T → real::T`         | trig functions          |
| `sqrt`, `pow`, `log`   | `real::T → real::T`         | math functions          |
| `abs`, `ceil`, `floor` | `real::T → real::T`         | rounding functions      |

**************************************************************************

## constants

| constant | value             |
|----------|-------------------|
| `pi`     | 3.141592653589793 |
| `e`      | 2.718281828459045 |