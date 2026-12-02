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

```mtron_pre
[-- current system time --]
datetime_now()

[-- from record (goes through .as(uri::T) first) --]
[host=><2024.12>,port=>25,path=>[<>,<09>,<00>,<00>,<000>],/
 c=>[min=>1,max=>1],q=>[tz=>'-0500']].as(uri::T).as(datetime::T)

[-- from string-encoded URI --]
<//2024.12:25/09/00/00/000?tz=-0500>.as(datetime::T)
```

#### typed vs bare uris

Bare URIs like `<//2024.12:25/...>` work with standard URI operations (`>>host`, `>>port`, `>>path`). The datetime
vocabulary (`year`, `month`, `day`, etc.) only works on explicitly typed datetimes:

```mtron_pre
[-- rec projections of uri components --]
<//2024.12:25/09/00/00/000?tz=-0500>.as(rec::T)>>host
<//2024.12:25/09/00/00/000?tz=-0500>.as(rec::T)>>port

[-- vocabulary projections require datetime::T typing --]
datetime::<//2024.12:25/09/00/00/000?tz=-0500>>>year
datetime::<//2024.12:25/09/00/00/000?tz=-0500>>>month
datetime::<//2024.12:25/09/00/00/000?tz=-0500>>>day
datetime::<//2024.12:25/09/00/00/000?tz=-0500>>>tz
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

```mtron_pre
datetime::<//2024.12:25/09/00/00/000?tz=-0500>>>{year,month,day}
datetime::<//2024.12:25/09/00/00/000?tz=-0500>.as(rec::T)>>host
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

```mtron_pre
<//2024.13:25/09/00/00/000?tz=-0500>.?datetime::T [-- month 13 (bad)   --]
<//2024.12:25/09/60/00/000?tz=-0500>.?datetime::T [-- second 60 (bad)  --]
<//2024.12:25/09/00/00>.?datetime::T              [-- missing tz (bad) --]
```

#### mutating and filtering

All standard uri operations apply: `==` (select), `?` (is), plus `>>=` (rec update) after `.as(rec::T)`.

```mtron_pre
[-- select mutation: change day --]
<//2024.12:25/09/00/00/000?tz=-0500>.as(rec::T)==[port=>31]>>port

[-- where filter: match day 25 --]
<//2024.12:25/09/00/00/000?tz=-0500>.as(rec::T)?[port=>25]
<//2024.12:25/09/00/00/000?tz=-0500>.as(rec::T)?[port=>26]

[-- rec update: change timezone --]
<//2024.12:25/09/00/00/000?tz=-0500>.as(rec::T)>>=[q=>[tz=>'+0000']]>>q>>tz
```

### time::T (`/m/math/time`)

`time::T` is a `real::T` refinement. The time unit types (`nanos::T` … `day::T`) convert to each other via `.as()`; a
conversion preserves the total millis, changing only the unit label.

#### conversion

```mtron_pre
[-- upward: value shrinks, unit grows --]
nanos::1000.0.as(micros::T)
micros::1000.0.as(millis::T)
millis::1000.0.as(second::T)
second::60.0.as(minute::T)
minute::60.0.as(hour::T)
hour::24.0.as(day::T)

[-- downward: value grows, unit shrinks --]
micros::1.0.as(nanos::T)
millis::1.0.as(micros::T)
second::1.0.as(millis::T)
minute::1.0.as(second::T)
hour::1.0.as(minute::T)
day::1.0.as(hour::T)

[-- multi-step: levels can be skipped --]
nanos::3600000000000.0.as(hour::T)
micros::3600000000.0.as(hour::T)
millis::3600000.0.as(hour::T)
millis::86400000.0.as(day::T)

[-- fractional values are preserved --]
hour::36.0.as(day::T)
second::90.0.as(minute::T)
day::1.5.as(hour::T)
nanos::5400000000000.0.as(hour::T)
micros::1500000.0.as(second::T)
hour::0.5.as(nanos::T)

[-- bare real: re-label only, no conversion --]
30000.0.as(minute::T)
```

A converted value tests as its target unit:

```mtron_pre
millis::1000.0.as(second::T).isa(second::T)
micros::1000.0.as(millis::T).isa(millis::T)
nanos::1000000.0.as(millis::T).isa(millis::T)
```

Time units require a real-backed value — an int-backed time is a type violation:

```mtron_pre
[ERROR] day::2.as(millis::T)         [-- int-backed time (bad) --]
[ERROR] hour::2.as(minute::T)        [-- int-backed time (bad) --]
[ERROR] nanos::2.as(millis::T)       [-- int-backed time (bad) --]
[ERROR] micros::2.as(millis::T)      [-- int-backed time (bad) --]
```

#### relational operators

`eq`, `neq`, `lt`, `gt`, `lte`, and `gte` auto-convert across units before comparing:

```mtron_pre
[-- equality across units --]
nanos::1000.0.eq(micros::1.0)
micros::1000.0.eq(millis::1.0)
millis::1000.0.eq(second::1.0)
second::60.0.eq(minute::1.0)
minute::60.0.eq(hour::1.0)
day::1.0.eq(hour::24.0)

[-- ordering across units --]
nanos::500000.0.lt(millis::1.0)
micros::500.0.lt(millis::1.0)
second::60.0.gt(millis::500.0)
hour::12.0.lt(day::1.0)
minute::60.0.lte(hour::1.0)
minute::60.0.gte(hour::1.0)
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

```mtron_pre
[-- below threshold: unchanged --]
nanos::1999.0.normalize()
micros::1999.0.normalize()
millis::1500.0.normalize()

[-- cascade until stable --]
nanos::2000.0.normalize()
micros::2000.0.normalize()
millis::9000.0.normalize()
minute::150.0.normalize()
hour::72.0.normalize()
```

### datasize::T (`/m/math/datasize`)

`datasize::T` is a `real::T` refinement. The data size unit types (`bB::T` … `pB::T`) convert to each other via `.as()`
at a 1024 (binary) base; a conversion preserves the total bytes, changing only the unit label.

#### conversion

```mtron_pre
[-- upward: value shrinks, unit grows --]
bB::1024.0.as(kB::T)
kB::1024.0.as(mB::T)
mB::1024.0.as(gB::T)
gB::1024.0.as(tB::T)
tB::1024.0.as(pB::T)

[-- downward: value grows, unit shrinks --]
kB::1.0.as(bB::T)
mB::1.0.as(kB::T)
gB::1.0.as(mB::T)
tB::1.0.as(gB::T)
pB::1.0.as(tB::T)

[-- multi-step: levels can be skipped --]
bB::1073741824.0.as(gB::T)
bB::1125899906842624.0.as(pB::T)
kB::1099511627776.0.as(pB::T)

[-- larger values, both directions --]
kB::2048.0.as(mB::T)
mB::2.0.as(kB::T)

[-- bare real: re-label only, no conversion --]
1024.0.as(kB::T)
```

A converted value tests as its target unit:

```mtron_pre
bB::1024.0.as(kB::T).isa(kB::T)
```

#### relational operators

```mtron_pre
[-- equality across units --]
bB::1024.0.eq(kB::1.0)
bB::1048576.0.eq(mB::1.0)
gB::1024.0.eq(tB::1.0)
tB::1024.0.eq(pB::1.0)

[-- ordering of equal values --]
kB::1024.0.lte(mB::1.0)
kB::1024.0.gte(mB::1.0)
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

```mtron_pre
[-- below threshold: unchanged --]
bB::1500.0.normalize()
kB::1000.0.normalize()

[-- cascade until stable --]
bB::1048576.0.normalize()
kB::2048.0.normalize()
tB::2048.0.normalize()
```

### metric::T (`/m/math/metric`)

`metric::T` is a `real::T` refinement. The metric distance unit types (`mm::T` … `km::T`) convert to each other via
`.as()` at decimal ratios (the base unit is the millimeter); a conversion preserves the total millimeters, changing
only the unit label.

#### conversion

```mtron_pre
[-- upward: value shrinks, unit grows --]
mm::1000.0.as(meter::T)
cm::100.0.as(meter::T)
dm::10.0.as(meter::T)

[-- downward: value grows, unit shrinks --]
meter::1.0.as(cm::T)
km::1.0.as(meter::T)

[-- multi-step: levels can be skipped --]
mm::1500000.0.as(km::T)
km::0.5.as(cm::T)

[-- cross-system: metric → imperial (25.4 mm = 1 inch) --]
meter::1.0.as(inch::T)
mm::127.0.as(inch::T)
km::1.0.as(mile::T)

[-- cross-system: imperial → metric --]
inch::1.0.as(cm::T)
yard::1.0.as(meter::T)
mile::1.0.as(km::T)

[-- bare real: re-label only, no conversion --]
5.0.as(meter::T)
```

A converted value tests as its target unit:

```mtron_pre
mm::1000.0.as(meter::T).isa(meter::T)
```

#### relational operators

```mtron_pre
[-- equality across units --]
mm::1000.0.eq(meter::1.0)
cm::100.0.eq(meter::1.0)
km::1.0.eq(mm::1000000.0)
```

#### normalize

`normalize()` cascades upward while the value reaches ~2× the next larger unit, until stable:

| from  | threshold | to    |
|-------|-----------|-------|
| mm    | ≥ 20      | cm    |
| cm    | ≥ 20      | dm    |
| dm    | ≥ 20      | meter |
| meter | ≥ 2000    | km    |

```mtron_pre
[-- below threshold: unchanged --]
mm::19.0.normalize()
km::1.5.normalize()

[-- cascade until stable --]
mm::150.0.normalize()
cm::25.0.normalize()
dm::25.0.normalize()
meter::2500.0.normalize()
```

### imperial::T (`/m/math/imperial`)

`imperial::T` is a `real::T` refinement. The imperial distance unit types (`inch::T` … `mile::T`) convert to each other
via `.as()` at exact ratios (the base unit is the inch); a conversion preserves the total inches, changing only the
unit label.

#### conversion

```mtron_pre
[-- upward: value shrinks, unit grows --]
inch::12.0.as(foot::T)
foot::3.0.as(yard::T)
yard::1760.0.as(mile::T)

[-- downward: value grows, unit shrinks --]
foot::1.0.as(inch::T)
yard::1.0.as(foot::T)
mile::1.0.as(yard::T)

[-- multi-step: levels can be skipped --]
inch::18.0.as(foot::T)
yard::2200.0.as(mile::T)
mile::1.5.as(inch::T)

[-- cross-system: imperial → metric (25.4 mm = 1 inch) --]
inch::1.0.as(mm::T)
foot::1.0.as(meter::T)
mile::1.0.as(km::T)

[-- bare real: re-label only, no conversion --]
5.0.as(foot::T)
```

A converted value tests as its target unit:

```mtron_pre
inch::12.0.as(foot::T).isa(foot::T)
```

#### relational operators

```mtron_pre
[-- equality across units --]
inch::12.0.eq(foot::1.0)
yard::1.0.eq(foot::3.0)
mile::1.0.eq(yard::1760.0)
```

#### normalize

`normalize()` cascades upward while the value reaches ~2× the next larger unit, until stable:

| from | threshold | to   |
|------|-----------|------|
| inch | ≥ 24      | foot |
| foot | ≥ 6       | yard |
| yard | ≥ 3520    | mile |

```mtron_pre
[-- below threshold: unchanged --]
inch::23.0.normalize()
mile::1.5.normalize()

[-- cascade until stable --]
inch::48.0.normalize()
foot::15.0.normalize()
yard::7200.0.normalize()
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
