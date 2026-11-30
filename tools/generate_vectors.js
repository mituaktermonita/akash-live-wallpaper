#!/usr/bin/env node
/**
 * Reference-vector generator for the Akash astronomy app.
 *
 * Every number written by this script is computed by the third-party
 * `astronomy-engine` npm package. No positional/phase formula is implemented
 * here. The dependency is pinned to EXACTLY the version currently published at
 * https://registry.npmjs.org/astronomy-engine/latest (2.1.19, MIT), and the
 * script refuses to run against any other version so vectors stay reproducible.
 * API reference: https://github.com/cosinekitty/astronomy/blob/master/source/js/README.md
 *
 * HOW TO RUN (Node.js >= 18; npm install into any temp dir is fine):
 *
 *   mkdir -p /tmp/akash-vectors && cd /tmp/akash-vectors
 *   npm init -y
 *   npm install astronomy-engine@2.1.19
 *   NODE_PATH=/tmp/akash-vectors/node_modules \
 *     node /opt/data/work/akash/tools/generate_vectors.js
 *
 * Output defaults to /opt/data/work/akash/test_vectors.json.
 * Override with AKASH_VECTORS_OUT=/some/other/path.json.
 *
 * The output is byte-for-byte deterministic: no wall-clock timestamp is
 * embedded. Re-running against the pinned version must produce an identical file.
 */

'use strict';

const fs = require('node:fs');
const path = require('node:path');

// ---------------------------------------------------------------------------
// Pinned dependency and resolution guard
// ---------------------------------------------------------------------------

const PINNED_VERSION = '2.1.19'; // from registry.npmjs.org/astronomy-engine/latest
const VECTOR_REVISION = 1;       // bump when scenarios/checks change
const OUT_PATH =
  process.env.AKASH_VECTORS_OUT || '/opt/data/work/akash/test_vectors.json';

const astro = require('astronomy-engine');
const {
  Body,
  Observer,
  Equator,
  Horizon,
  Illumination,
  MoonPhase,
  SearchMoonPhase,
  SearchMoonQuarter,
  NextMoonQuarter,
} = astro;

/** Read the installed version from disk; astronomy-engine does not export package.json. */
function installedVersion() {
  const entry = require.resolve('astronomy-engine');
  let dir = path.dirname(entry);
  for (;;) {
    const candidate = path.join(dir, 'package.json');
    if (fs.existsSync(candidate)) {
      try {
        const pkg = JSON.parse(fs.readFileSync(candidate, 'utf8'));
        if (pkg.name === 'astronomy-engine') return pkg.version;
      } catch (_e) {
        // keep walking upward
      }
    }
    const parent = path.dirname(dir);
    if (parent === dir) return null;
    dir = parent;
  }
}

const foundVersion = installedVersion();
if (foundVersion !== PINNED_VERSION) {
  throw new Error(
    `astronomy-engine version mismatch: expected ${PINNED_VERSION}, found ` +
      `${foundVersion || 'unknown'}. Install with: npm install astronomy-engine@${PINNED_VERSION}`
  );
}

// ---------------------------------------------------------------------------
// Test matrix
// ---------------------------------------------------------------------------

const BODIES = [
  ['Sun', Body.Sun],
  ['Moon', Body.Moon],
  ['Mercury', Body.Mercury],
  ['Venus', Body.Venus],
  ['Mars', Body.Mars],
  ['Jupiter', Body.Jupiter],
  ['Saturn', Body.Saturn],
];

const LOCATIONS = [
  {
    id: 'dhaka',
    name: 'Dhaka, Bangladesh',
    latitude: 23.8103,
    longitude: 90.4125,
    height: 5,
  },
  {
    id: 'oslo',
    name: 'Oslo, Norway (northern city, >55N)',
    latitude: 59.9139,
    longitude: 10.7522,
    height: 23,
  },
  {
    id: 'sydney',
    name: 'Sydney, Australia (southern city, <0 lat)',
    latitude: -33.8688,
    longitude: 151.2093,
    height: 58,
  },
];

// At least three distinct date/time/location combinations; Dhaka appears twice.
const SCENARIOS = [
  { id: 'dhaka-noon-2026-01-15', date_utc: '2026-01-15T12:00:00Z', location: 'dhaka' },
  { id: 'dhaka-evening-2026-06-21', date_utc: '2026-06-21T18:00:00Z', location: 'dhaka' },
  { id: 'oslo-noon-2026-01-15', date_utc: '2026-01-15T12:00:00Z', location: 'oslo' },
  { id: 'sydney-noon-2026-01-15', date_utc: '2026-01-15T12:00:00Z', location: 'sydney' },
  {
    id: 'dhaka-eclipse-2024-04-08',
    date_utc: '2024-04-08T18:21:00Z',
    location: 'dhaka',
  },
];

// Independently published anchor times (UTC, minute precision) from Fred
// Espenak's NASA "Phases of the Moon: 2001 to 2025" table.
const PHASE_CHECKS = [
  {
    name: 'New moon / total solar eclipse of 2024-04-08',
    phase: 'new',
    target_longitude_deg: 0,
    search_from_utc: '2024-04-01T00:00:00Z',
    limit_days: 15,
    known_utc: '2024-04-08T18:21:00Z',
    known_source: 'NASA/Espenak phases of the Moon 2001-2025',
  },
  {
    name: 'Full moon of 2024-04-23',
    phase: 'full',
    target_longitude_deg: 180,
    search_from_utc: '2024-04-15T00:00:00Z',
    limit_days: 15,
    known_utc: '2024-04-23T23:49:00Z',
    known_source: 'NASA/Espenak phases of the Moon 2001-2025',
  },
  {
    name: 'New moon / annular solar eclipse of 2024-10-02',
    phase: 'new',
    target_longitude_deg: 0,
    search_from_utc: '2024-09-25T00:00:00Z',
    limit_days: 15,
    known_utc: '2024-10-02T18:49:00Z',
    known_source: 'NASA/Espenak phases of the Moon 2001-2025',
  },
  {
    name: 'Full moon of 2024-10-17',
    phase: 'full',
    target_longitude_deg: 180,
    search_from_utc: '2024-10-10T00:00:00Z',
    limit_days: 15,
    known_utc: '2024-10-17T11:26:00Z',
    known_source: 'NASA/Espenak phases of the Moon 2001-2025',
  },
];

// ---------------------------------------------------------------------------
// Helpers
// ---------------------------------------------------------------------------

/** Wrap an angle difference into (-180, +180]. */
function wrapDegrees(d) {
  return ((d % 360) + 540) % 360 - 180;
}

/**
 * Topocentric horizontal coordinates for a body.
 *
 * v2.1.19 exposes Horizon(date, observer, ra, dec, refraction) only -- there is
 * no Horizon(body, ...) overload in this release. Equator(..., ofdate=true,
 * aberration=true) supplies the mean-equinox-of-date RA/Dec that Horizon needs.
 */
function horizontalPosition(date, observer, body) {
  const eq = Equator(body, date, observer, true, true);
  const hz = Horizon(date, observer, eq.ra, eq.dec, 'normal');
  return {
    altitude_deg: hz.altitude,
    azimuth_deg: hz.azimuth,
    ra_hours_of_date: hz.ra,
    dec_deg_of_date: hz.dec,
  };
}

/** Moon illuminated fraction + phase angle, exactly as reported by the library. */
function moonIllumination(date) {
  const info = Illumination(Body.Moon, date);
  return {
    illuminated_fraction: info.phase_fraction,
    phase_angle_deg: info.phase_angle,
    visual_magnitude: info.mag,
    heliocentric_distance_au: info.helio_dist,
    geocentric_distance_au: info.geo_dist,
    phase_longitude_deg: MoonPhase(date),
  };
}

/** New/full moon event search plus comparison against a published UTC time. */
function makePhaseCheck(spec) {
  const event = SearchMoonPhase(
    spec.target_longitude_deg,
    new Date(spec.search_from_utc),
    spec.limit_days
  );
  if (!event) {
    throw new Error(`SearchMoonPhase found no ${spec.phase} moon for ${spec.name}`);
  }
  const knownMs = Date.parse(spec.known_utc);
  const deltaMinutes = (event.date.getTime() - knownMs) / 60000;
  const phaseDeg = MoonPhase(event);
  const phaseErrorDeg = wrapDegrees(phaseDeg - spec.target_longitude_deg);

  return {
    name: spec.name,
    phase: spec.phase,
    target_longitude_deg: spec.target_longitude_deg,
    search_from_utc: spec.search_from_utc,
    search_limit_days: spec.limit_days,
    engine_event_utc: event.toString(),
    engine_phase_longitude_deg: phaseDeg,
    illumination_at_event: moonIllumination(event),
    known_reference_utc: spec.known_utc,
    known_reference_source: spec.known_source,
    delta_minutes_vs_known: deltaMinutes,
    phase_error_deg_at_event: phaseErrorDeg,
    within_tolerance:
      Math.abs(deltaMinutes) <= 15 && Math.abs(phaseErrorDeg) <= 0.05,
  };
}

// ---------------------------------------------------------------------------
// Build the document
// ---------------------------------------------------------------------------

const locationById = Object.fromEntries(LOCATIONS.map((l) => [l.id, l]));

const phaseChecks = PHASE_CHECKS.map(makePhaseCheck);

const horizonVectors = SCENARIOS.map((sc) => {
  const loc = locationById[sc.location];
  if (!loc) throw new Error(`Unknown location id: ${sc.location}`);
  const observer = new Observer(loc.latitude, loc.longitude, loc.height);
  const date = new Date(sc.date_utc);
  const positions = {};
  for (const [name, body] of BODIES) {
    positions[name] = horizontalPosition(date, observer, body);
  }
  return {
    id: sc.id,
    date_utc: sc.date_utc,
    location_id: loc.id,
    location_name: loc.name,
    observer: {
      latitude_deg: loc.latitude,
      longitude_deg: loc.longitude,
      height_m: loc.height,
    },
    positions,
  };
});

const moonIlluminationVectors = SCENARIOS.map((sc) => ({
  id: `illum-${sc.id}`,
  date_utc: sc.date_utc,
  ...moonIllumination(new Date(sc.date_utc)),
}));

// A short quarter-phase series, generated purely by the library, provides
// additional self-consistency vectors beyond the four NASA-anchored checks.
let quarter = SearchMoonQuarter(new Date('2026-01-01T00:00:00Z'));
const quarterNames = ['new', 'first_quarter', 'full', 'third_quarter'];
const moonQuarterSeries = [];
for (let i = 0; i < 8; i += 1) {
  moonQuarterSeries.push({
    quarter_code: quarter.quarter,
    phase: quarterNames[quarter.quarter],
    event_utc: quarter.time.toString(),
    phase_longitude_deg: MoonPhase(quarter.time),
  });
  quarter = NextMoonQuarter(quarter);
}

const document = {
  schema_version: 1,
  vector_revision: VECTOR_REVISION,
  generator: {
    library: 'astronomy-engine',
    pinned_version: PINNED_VERSION,
    registry_source: 'https://registry.npmjs.org/astronomy-engine/latest',
    license: 'MIT',
    api_docs:
      'https://github.com/cosinekitty/astronomy/blob/master/source/js/README.md',
    used_api: [
      'Body',
      'Observer(latitude, longitude, height)',
      'Equator(body, date, observer, ofdate=true, aberration=true)',
      'Horizon(date, observer, ra, dec, refraction="normal")',
      'Illumination(Body.Moon, date)',
      'MoonPhase(date)',
      'SearchMoonPhase(targetLon, dateStart, limitDays)',
      'SearchMoonQuarter(dateStart)',
      'NextMoonQuarter(mq)',
    ],
    deterministic: true,
    note: 'All numeric values are produced by astronomy-engine; no local formulas.',
  },
  conventions: {
    time: 'ISO 8601 UTC; input dates are JavaScript Date objects built from Z-suffixed strings',
    azimuth_deg:
      'degrees clockwise from true north: 0=N, 90=E, 180=S, 270=W, range [0,360)',
    altitude_deg:
      'degrees above the horizon, positive up, range [-90,+90]; includes "normal" atmospheric refraction',
    ra_hours_of_date: 'right ascension in sidereal hours [0,24), mean equinox of date',
    dec_deg_of_date: 'declination in degrees [-90,+90], mean equator of date',
    horizontal_method:
      'Equator(..., ofdate=true, aberration=true) -> Horizon(date, observer, ra, dec, "normal")',
    illuminated_fraction:
      'Illumination(Body.Moon, date).phase_fraction, range [0,1]',
    phase_angle_deg: 'Illumination(Body.Moon, date).phase_angle, in degrees',
    phase_longitude_deg:
      'MoonPhase(date) = Sun->Moon ecliptic longitude difference; 0=new, 90=first quarter, 180=full, 270=third quarter',
    phase_check_tolerance:
      'within_tolerance = |delta_minutes_vs_known| <= 15 AND |phase_error_deg_at_event| <= 0.05',
  },
  locations: LOCATIONS,
  bodies: BODIES.map(([name]) => name),
  horizon_vectors: horizonVectors,
  moon_illumination: moonIlluminationVectors,
  moon_phase_checks: phaseChecks,
  moon_quarter_series: moonQuarterSeries,
};

fs.mkdirSync(path.dirname(OUT_PATH), { recursive: true });
fs.writeFileSync(OUT_PATH, JSON.stringify(document, null, 2) + '\n', 'utf8');

const failed = phaseChecks.filter((c) => !c.within_tolerance);
process.stdout.write(
  `Wrote ${OUT_PATH}\n` +
    `  ${horizonVectors.length} horizon scenarios x ${BODIES.length} bodies\n` +
    `  ${moonIlluminationVectors.length} illumination vectors\n` +
    `  ${phaseChecks.length} NASA-anchored phase checks (${failed.length} outside tolerance)\n` +
    `  ${moonQuarterSeries.length} quarter-phase vectors\n`
);
if (failed.length > 0) {
  for (const c of failed) {
    process.stderr.write(
      `WARNING: ${c.name}: ${c.delta_minutes_vs_known.toFixed(2)} min from published time\n`
    );
  }
  process.exitCode = 1;
}
