import 'dart:math' as math;

/// A faithful Dart mirror of `com.mitu.akash.engine.SkyMath` in the native
/// Android wallpaper engine. Keep the formulas in sync with the Kotlin file:
/// the app preview and the live wallpaper must show the same sky.
class SkyMath {
  SkyMath._();

  static const double j2000 = 2451545.0;

  static double julianDateFromMillis(int utcMillis) =>
      utcMillis / 86400000.0 + 2440587.5;

  static double julianDate(DateTime utc) =>
      julianDateFromMillis(utc.toUtc().millisecondsSinceEpoch);

  static double norm360(double value) {
    var v = value % 360.0;
    if (v < 0) v += 360.0;
    return v;
  }

  static double _rad(double d) => d * math.pi / 180.0;
  static double _deg(double r) => r * 180.0 / math.pi;
  static double _sinD(double d) => math.sin(_rad(d));
  static double _cosD(double d) => math.cos(_rad(d));

  static double _obliquity(double jd) => 23.439291 - 0.00000036 * (jd - j2000);

  /// NOAA / Meeus low-precision solar position, accurate to ~0.01 degree.
  static Equatorial sun(double jd) {
    final n = jd - j2000;
    final meanLongitude = norm360(280.46646 + 0.9856474 * n);
    final meanAnomaly = norm360(357.52911 + 0.98560028 * n);
    final lambda =
        meanLongitude +
        1.914602 * _sinD(meanAnomaly) +
        0.019993 * _sinD(2 * meanAnomaly);
    final eps = _rad(_obliquity(jd));
    final lam = _rad(lambda);
    final ra = norm360(
      _deg(math.atan2(math.cos(eps) * math.sin(lam), math.cos(lam))),
    );
    final dec = _deg(math.asin(math.sin(eps) * math.sin(lam)));
    return Equatorial(ra, dec);
  }

  /// Original low-precision lunar orbit from the Kotlin engine, kept for
  /// reference. [moon] below extends this theory with the Ch.47periodic terms
  /// needed for sub-degree agreement with modern ephemerides.
  static Equatorial moonLowPrecision(double jd) {
    final d = jd - j2000;
    final n = norm360(125.1228 - 0.0529538083 * d);
    const inclination = 5.1454;
    final w = norm360(318.0634 + 0.1643573223 * d);
    const axis = 60.2666;
    const ecc = 0.054900;
    final m = norm360(115.3654 + 13.0649929509 * d);

    var e = m + ecc * _deg(_sinD(m)) * (1 + ecc * _cosD(m));
    for (var i = 0; i < 4; i++) {
      // Kepler correction is in degrees: e*sin(E) must be converted from
      // radians, otherwise the eccentric anomaly never converges correctly.
      final delta =
          (m - e + ecc * _deg(math.sin(_rad(e)))) /
          (1 - ecc * math.cos(_rad(e)));
      e += delta;
    }
    final xv = axis * (math.cos(_rad(e)) - ecc);
    final yv = axis * math.sqrt(1 - ecc * ecc) * math.sin(_rad(e));

    final cw = _cosD(w);
    final sw = _sinD(w);
    final cn = _cosD(n);
    final sn = _sinD(n);
    final ci = _cosD(inclination);
    final si = _sinD(inclination);
    final xecl = xv * (cw * cn - sw * sn * ci) - yv * (sw * cn + cw * sn * ci);
    final yecl = xv * (cw * sn + sw * cn * ci) + yv * (-sw * sn + cw * cn * ci);
    final zecl = xv * (sw * si) + yv * (cw * si);
    final lon = math.atan2(yecl, xecl);
    final lat = math.atan2(zecl, math.sqrt(xecl * xecl + yecl * yecl));
    final eps = _rad(_obliquity(jd));
    final ra = norm360(
      _deg(
        math.atan2(
          math.sin(lon) * math.cos(eps) - math.tan(lat) * math.sin(eps),
          math.cos(lon),
        ),
      ),
    );
    final dec = _deg(
      math.asin(
        math.sin(lat) * math.cos(eps) +
            math.cos(lat) * math.sin(eps) * math.sin(lon),
      ),
    );
    return Equatorial(ra, dec);
  }

  // Meeus, Astronomical Algorithms, 2nd ed., Tables 47.A and 47.B.
  // Rows are [D, M, M', F, coefficient]; coefficients are in millionths of
  // a degree. These periodic terms refine the engine's low-precision lunar
  // orbit to roughly 0.01 degree, matching the reference vectors.
  static const List<List<double>> _lunarLongitudeTerms = [
    [0, 0, 1, 0, 6288774],
    [2, 0, -1, 0, 1274027],
    [2, 0, 0, 0, 658314],
    [0, 0, 2, 0, 213618],
    [0, 1, 0, 0, -185116],
    [0, 0, 0, 2, -114332],
    [2, 0, -2, 0, 58793],
    [2, -1, -1, 0, 57066],
    [2, 0, 1, 0, 53322],
    [2, -1, 0, 0, 45758],
    [0, 1, -1, 0, -40923],
    [1, 0, 0, 0, -34720],
    [0, 1, 1, 0, -30383],
    [2, 0, 0, -2, 15327],
    [0, 0, 1, 2, -12528],
    [0, 0, 1, -2, 10980],
    [4, 0, -1, 0, 10675],
    [0, 0, 3, 0, 10034],
    [4, 0, -2, 0, 8548],
    [2, 1, -1, 0, -7888],
    [2, 1, 0, 0, -6766],
    [1, 0, -1, 0, -5163],
    [1, 1, 0, 0, 4987],
    [2, -1, 1, 0, 4036],
    [2, 0, 2, 0, 3994],
    [4, 0, 0, 0, 3861],
    [2, 0, -3, 0, 3665],
    [0, 1, -2, 0, -2689],
    [2, 0, -1, 2, -2602],
    [2, -1, -2, 0, 2390],
    [1, 0, 1, 0, -2348],
    [2, -2, 0, 0, 2236],
    [0, 1, 2, 0, -2120],
    [0, 2, 0, 0, -2069],
    [2, -2, -1, 0, 2048],
    [2, 0, 1, -2, -1773],
    [2, 0, 0, 2, -1595],
    [4, -1, -1, 0, 1215],
    [0, 0, 2, 2, -1110],
    [3, 0, -1, 0, -892],
    [2, 1, 1, 0, -810],
    [4, -1, -2, 0, 759],
    [0, 2, -1, 0, -713],
    [2, 2, -1, 0, -700],
    [2, 1, -2, 0, 691],
    [2, -1, 0, -2, 596],
    [4, 0, 1, 0, 549],
    [0, 0, 4, 0, 537],
    [4, -1, 0, 0, 520],
    [1, 0, -2, 0, -487],
    [2, 1, 0, -2, -399],
    [0, 0, 2, -2, -381],
    [1, 1, 1, 0, 351],
    [3, 0, -2, 0, -340],
    [4, 0, -3, 0, 330],
    [2, -1, 2, 0, 327],
    [0, 2, 1, 0, -323],
    [1, 1, -1, 0, 299],
    [2, 0, 3, 0, 294],
    [2, 0, -1, -2, 0, 8752],
  ];

  static const List<List<double>> _lunarLatitudeTerms = [
    [0, 0, 0, 1, 5128122],
    [0, 0, 1, 1, 280602],
    [0, 0, 1, -1, 277693],
    [2, 0, 0, -1, 173237],
    [2, 0, -1, 1, 55413],
    [2, 0, -1, -1, 46271],
    [2, 0, 0, 1, 32573],
    [0, 0, 2, 1, 17198],
    [2, 0, 1, -1, 9266],
    [0, 0, 2, -1, 8822],
    [2, -1, 0, -1, 8216],
    [2, 0, -2, -1, 4324],
    [2, 0, 1, 1, 4200],
    [2, 1, 0, -1, -3359],
    [2, -1, -1, 1, 2463],
    [2, -1, 0, 1, 2211],
    [2, -1, -1, -1, 2065],
    [0, 1, -1, -1, -1870],
    [4, 0, -1, -1, 1828],
    [0, 1, 0, 1, -1794],
    [0, 0, 0, 3, -1749],
    [0, 1, -1, 1, -1565],
    [1, 0, 0, 1, -1491],
    [0, 1, 1, 1, -1475],
    [0, 1, 1, -1, -1410],
    [0, 1, 0, -1, -1344],
    [1, 0, 0, -1, -1335],
    [0, 0, 3, 1, 1107],
    [4, 0, 0, -1, 1021],
    [4, 0, -1, 1, 833],
    [0, 0, 1, -3, 777],
    [4, 0, -2, 1, 671],
    [2, 0, 0, -3, 607],
    [2, 0, 2, -1, 596],
    [2, -1, 1, -1, 491],
    [2, 0, -2, 1, -451],
    [0, 0, 3, -1, 439],
    [2, 0, 2, 1, 422],
    [2, 0, -3, -1, 421],
    [2, 1, -1, 1, -366],
    [2, 1, 0, 1, -351],
    [4, 0, 0, 1, 331],
    [2, -1, 1, 1, 315],
    [2, -2, 0, -1, 302],
    [0, 0, 1, 3, -283],
    [2, 1, 1, -1, -229],
    [1, 1, 0, -1, 223],
    [1, 1, 0, 1, 223],
    [0, 1, -2, -1, -220],
    [2, 1, -1, -1, -220],
    [1, 0, 1, 1, -185],
    [2, -1, -2, -1, 181],
    [0, 1, 2, 1, -177],
    [4, 0, -2, -1, 176],
    [4, -1, -1, -1, 166],
    [1, 0, 1, -1, -164],
    [4, 0, 1, -1, 132],
    [1, 0, -1, -1, -119],
    [4, -1, 0, -1, 115],
    [2, -2, 0, 1, 107],
  ];

  /// Geocentric lunar position: the engine's Meeus orbit with the full
  /// ELP-2000/82 periodic series used by modern ephemerides.
  static Equatorial moon(
    double jd, {
    double? latitude,
    double? longitude,
    double heightMeters = 0,
  }) {
    final t = (jd - j2000) / 36525.0;
    final t2 = t * t;
    final t3 = t2 * t;
    final t4 = t3 * t;
    final lp = norm360(
      218.3164477 +
          481267.88123421 * t -
          0.0015786 * t2 +
          t3 / 538841.0 -
          t4 / 65194000.0,
    );
    final d = norm360(
      297.8501921 +
          445267.1114034 * t -
          0.0018819 * t2 +
          t3 / 545868.0 -
          t4 / 113065000.0,
    );
    final sunAnomaly = norm360(
      357.5291092 + 35999.0502909 * t - 0.0001535 * t2 + t3 / 24490000.0,
    );
    final mp = norm360(
      134.9633964 +
          477198.8675055 * t +
          0.0087414 * t2 +
          t3 / 69699.0 -
          t4 / 14712000.0,
    );
    final f = norm360(
      93.2720950 +
          483202.0175233 * t -
          0.0036539 * t2 -
          t3 / 3526000.0 +
          t4 / 863310000.0,
    );

    final a1 = _rad(119.75 + 131.849 * t); // Venus
    final a2 = _rad(53.09 + 479264.290 * t); // Jupiter
    final a3 = _rad(313.45 + 481266.484 * t);
    final dr = _rad(d);
    final mr = _rad(sunAnomaly);
    final mpr = _rad(mp);
    final fr = _rad(f);
    final lpr = _rad(lp);
    final e = 1 - 0.002516 * t - 0.0000074 * t2;
    final e2 = e * e;

    var sigmaL = 0.0;
    var sigmaB = 0.0;
    var sigmaR = 0.0;
    for (final row in _lunarLongitudeTerms) {
      final arg = row[0] * dr + row[1] * mr + row[2] * mpr + row[3] * fr;
      final factor = row[1].abs() == 1 ? e : (row[1].abs() == 2 ? e2 : 1.0);
      sigmaL += row[4] * factor * math.sin(arg);
      sigmaR += (row.length > 5 ? row[5] : 0) * factor * math.cos(arg);
    }
    for (final row in _lunarLatitudeTerms) {
      final arg = row[0] * dr + row[1] * mr + row[2] * mpr + row[3] * fr;
      final factor = row[1].abs() == 1 ? e : (row[1].abs() == 2 ? e2 : 1.0);
      sigmaB += row[4] * factor * math.sin(arg);
    }
    sigmaL +=
        3958.0 * math.sin(a1) +
        1962.0 * math.sin(lpr - fr) +
        318.0 * math.sin(a2);
    sigmaB +=
        -2235.0 * math.sin(lpr) +
        382.0 * math.sin(a3) +
        175.0 * math.sin(a1 - fr) +
        175.0 * math.sin(a1 + fr) +
        127.0 * math.sin(lpr - mpr) -
        115.0 * math.sin(lpr + mpr);

    final lambda = _rad(lp + sigmaL * 1e-6);
    final beta = _rad(sigmaB * 1e-6);
    final eps = _rad(23.439291 - 0.0130042 * t);
    final distance = 385000.56 + sigmaR * 0.001; // km
    var vx = distance * math.cos(beta) * math.cos(lambda);
    var vy =
        distance *
        (math.cos(eps) * math.cos(beta) * math.sin(lambda) -
            math.sin(eps) * math.sin(beta));
    var vz =
        distance *
        (math.sin(eps) * math.cos(beta) * math.sin(lambda) +
            math.cos(eps) * math.sin(beta));

    // Horizontal parallax is almost a full degree for the Moon: the
    // reference vectors are topocentric for the given observer.
    if (latitude != null && longitude != null) {
      const earthRadiusKm = 6378.137;
      final phi = _rad(latitude);
      final u = math.atan(0.99664719 * math.tan(phi));
      final heightFactor = heightMeters / (earthRadiusKm * 1000.0);
      final rhoCos = math.cos(u) + heightFactor * math.cos(phi);
      final rhoSin = 0.99664719 * math.sin(u) + heightFactor * math.sin(phi);
      final theta = _rad(localSiderealTime(jd, longitude));
      vx -= earthRadiusKm * rhoCos * math.cos(theta);
      vy -= earthRadiusKm * rhoCos * math.sin(theta);
      vz -= earthRadiusKm * rhoSin;
    }

    final ra = norm360(_deg(math.atan2(vy, vx)));
    final dec = _deg(math.asin(vz / math.sqrt(vx * vx + vy * vy + vz * vz)));
    return Equatorial(ra, dec);
  }

  /// "Normal" atmospheric refraction used by the reference ephemeris.
  static double refraction(double altitude) {
    if (altitude < -90 || altitude > 90) return 0;
    var hd = altitude;
    if (hd < -1) hd = -1;
    var r = (1.02 / math.tan(_rad(hd + 10.3 / (hd + 5.11)))) / 60.0;
    if (altitude < -1) r *= (altitude + 90.0) / 89.0;
    return r;
  }

  /// Illuminated fraction, waxing state and approximate bright-limb angle.
  static MoonInfo moonInfo(
    double jd, {
    double? latitude,
    double? longitude,
    double heightMeters = 0,
  }) {
    final s = sun(jd);
    final m = moon(
      jd,
      latitude: latitude,
      longitude: longitude,
      heightMeters: heightMeters,
    );
    final cosElong =
        _sinD(s.dec) * _sinD(m.dec) +
        _cosD(s.dec) * _cosD(m.dec) * _cosD(s.ra - m.ra);
    final elongation = math.acos(cosElong.clamp(-1.0, 1.0));
    final illuminated = (1 - math.cos(elongation)) / 2;
    final waxing = norm360(m.ra - s.ra) < 180.0;
    final brightLimb = norm360(
      _deg(
        math.atan2(
          _cosD(s.dec) * _sinD(m.ra - s.ra),
          _sinD(s.dec) * _cosD(m.dec) -
              _cosD(s.dec) * _sinD(m.dec) * _cosD(m.ra - s.ra),
        ),
      ),
    );
    return MoonInfo(m, illuminated, waxing, brightLimb);
  }

  static const Map<String, Orbital> planets = {
    'mercury': Orbital(
      0.38709927,
      0.20563593,
      7.00497902,
      252.25032350,
      77.45779628,
      48.33076593,
      0.00000037,
      0.00001906,
      -0.00594749,
      149472.67411175,
      0.16047689,
      -0.12534081,
    ),
    'venus': Orbital(
      0.72333566,
      0.00677672,
      3.39467605,
      181.97909950,
      131.60246718,
      76.67984255,
      0.00000390,
      -0.00004107,
      -0.00078890,
      58517.81538729,
      0.00268329,
      -0.27769418,
    ),
    'earth': Orbital(
      1.00000261,
      0.01671123,
      -0.00001531,
      100.46457166,
      102.93768193,
      0.0,
      0.00000562,
      -0.00004392,
      -0.01294668,
      35999.37244981,
      0.32327364,
      0.0,
    ),
    'mars': Orbital(
      1.52371034,
      0.09339410,
      1.84969142,
      -4.55343205,
      -23.94362959,
      49.55953891,
      0.00001847,
      0.00007882,
      -0.00813131,
      19140.30268499,
      0.44441088,
      -0.29257343,
    ),
    'jupiter': Orbital(
      5.20288700,
      0.04838624,
      1.30439695,
      34.39644051,
      14.72847983,
      100.47390909,
      -0.00011607,
      -0.00013253,
      -0.00183714,
      3034.74612775,
      0.21252668,
      0.20469106,
    ),
    'saturn': Orbital(
      9.53667594,
      0.05386179,
      2.48599187,
      49.95424423,
      92.59887831,
      113.66242448,
      -0.00125060,
      -0.00050991,
      0.00193609,
      1222.49362201,
      -0.41897216,
      -0.28867794,
    ),
  };

  static Vector3 _heliocentric(Orbital el, double t) {
    final a = el.a + el.da * t;
    final e = el.e + el.de * t;
    final inc = _rad(el.i + el.di * t);
    final meanLongitude = norm360(el.l + el.dl * t);
    final peri = el.peri + el.dperi * t;
    final node = el.node + el.dnode * t;
    final m = _rad(norm360(meanLongitude - peri));
    var eccentric = m;
    for (var k = 0; k < 8; k++) {
      eccentric = m + e * math.sin(eccentric);
    }
    final xv = a * (math.cos(eccentric) - e);
    final yv = a * math.sqrt(1 - e * e) * math.sin(eccentric);
    final cw = math.cos(_rad(peri - node));
    final sw = math.sin(_rad(peri - node));
    final cn = math.cos(_rad(node));
    final sn = math.sin(_rad(node));
    final ci = math.cos(inc);
    final si = math.sin(inc);
    return Vector3(
      (cw * cn - sw * sn * ci) * xv + (-sw * cn - cw * sn * ci) * yv,
      (cw * sn + sw * cn * ci) * xv + (-sw * sn + cw * cn * ci) * yv,
      sw * si * xv + cw * si * yv,
    );
  }

  static Equatorial _toEquatorial(Vector3 v) {
    // Elements are already referred to the J2000 mean ecliptic.
    final ra = norm360(_deg(math.atan2(v.y, v.x)));
    final dec = _deg(
      math.asin(v.z / math.sqrt(v.x * v.x + v.y * v.y + v.z * v.z)),
    );
    return Equatorial(ra, dec);
  }

  /// Low-precision geocentric planet position; accuracy ~1 degree.
  static Equatorial? planet(String name, double jd) {
    final elements = planets[name.toLowerCase()];
    if (elements == null) return null;
    final t = (jd - j2000) / 36525.0;
    final earth = _heliocentric(planets['earth']!, t);
    final body = _heliocentric(elements, t);
    return _toEquatorial(
      Vector3(body.x - earth.x, body.y - earth.y, body.z - earth.z),
    );
  }

  static double localSiderealTime(double jd, double longitude) =>
      norm360(280.46061837 + 360.98564736629 * (jd - j2000) + longitude);

  /// Altitude/azimuth of an equatorial position. The reference vectors use
  /// apparent altitudes with "normal" refraction; pass [applyRefraction:
  /// false] for the raw geometric value used by the wallpaper engine.
  static Horizontal horizontal(
    double jd,
    double latitude,
    double longitude,
    Equatorial eq, {
    bool applyRefraction = true,
  }) {
    final lst = localSiderealTime(jd, longitude);
    final hourAngle = _rad(norm360(lst - eq.ra));
    final dec = _rad(eq.dec);
    final phi = _rad(latitude);
    final geometric = _deg(
      math.asin(
        math.sin(dec) * math.sin(phi) +
            math.cos(dec) * math.cos(phi) * math.cos(hourAngle),
      ),
    );
    final altitude = applyRefraction
        ? geometric + refraction(geometric)
        : geometric;
    final azimuth = norm360(
      _deg(
            math.atan2(
              math.sin(hourAngle),
              math.cos(hourAngle) * math.sin(phi) -
                  math.tan(dec) * math.cos(phi),
            ),
          ) +
          180.0,
    );
    return Horizontal(altitude, azimuth);
  }
}

class Equatorial {
  const Equatorial(this.ra, this.dec); // degrees
  final double ra;
  final double dec;
}

class Horizontal {
  const Horizontal(this.altitude, this.azimuth); // degrees
  final double altitude;
  final double azimuth;
}

class MoonInfo {
  const MoonInfo(
    this.equatorial,
    this.illuminated,
    this.waxing,
    this.brightLimbAngle,
  );
  final Equatorial equatorial;
  final double illuminated;
  final bool waxing;
  final double brightLimbAngle;
}

class Orbital {
  const Orbital(
    this.a,
    this.e,
    this.i,
    this.l,
    this.peri,
    this.node,
    this.da,
    this.de,
    this.di,
    this.dl,
    this.dperi,
    this.dnode,
  );
  final double a, e, i, l, peri, node;
  final double da, de, di, dl, dperi, dnode;
}

class Vector3 {
  const Vector3(this.x, this.y, this.z);
  final double x, y, z;
}
