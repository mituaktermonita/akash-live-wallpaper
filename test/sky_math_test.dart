import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:akash/sky_math.dart';

void main() {
  // `flutter test` runs with the package root as the working directory.
  final data = jsonDecode(
    File('test_vectors.json').readAsStringSync(),
  ) as Map<String, dynamic>;

  const tolerance = 0.6; // degrees; includes "normal" refraction

  group('sky math matches astronomy-engine reference vectors', () {
    for (final entry in data['horizon_vectors'] as List<dynamic>) {
      final vector = entry as Map<String, dynamic>;
      test('${vector['id']}: Sun and Moon altitude/azimuth', () {
        final date = DateTime.parse(vector['date_utc'] as String);
        final jd = SkyMath.julianDate(date);
        final observer = vector['observer'] as Map<String, dynamic>;
        final latitude = (observer['latitude_deg'] as num).toDouble();
        final longitude = (observer['longitude_deg'] as num).toDouble();
        final height = (observer['height_m'] as num).toDouble();
        final positions = vector['positions'] as Map<String, dynamic>;

        for (final body in <String>['Sun', 'Moon']) {
          final equatorial = body == 'Sun'
              ? SkyMath.sun(jd)
              : SkyMath.moon(
                  jd,
                  latitude: latitude,
                  longitude: longitude,
                  heightMeters: height,
                );
          final horizontal = SkyMath.horizontal(
            jd,
            latitude,
            longitude,
            equatorial,
          );
          final expected = positions[body] as Map<String, dynamic>;

          final altitudeError =
              (horizontal.altitude -
                      (expected['altitude_deg'] as num).toDouble())
                  .abs();
          expect(
            altitudeError,
            lessThan(tolerance),
            reason: '$body altitude off by $altitudeError deg',
          );

          final azimuthError =
              ((horizontal.azimuth -
                      (expected['azimuth_deg'] as num).toDouble() +
                      540) %
                  360) -
              180;
          expect(
            azimuthError.abs(),
            lessThan(tolerance),
            reason: '$body azimuth off by $azimuthError deg',
          );
        }
      });
    }

    for (final entry in data['moon_illumination'] as List<dynamic>) {
      final vector = entry as Map<String, dynamic>;
      test('${vector['id']}: illuminated fraction', () {
        final jd = SkyMath.julianDate(
          DateTime.parse(vector['date_utc'] as String),
        );
        final illuminated = SkyMath.moonInfo(jd).illuminated;
        expect(
          (illuminated - (vector['illuminated_fraction'] as num).toDouble())
              .abs(),
          lessThan(0.02),
        );
      });
    }
  });

  test('refraction lifts a horizon object by about half a degree', () {
    final refraction = SkyMath.refraction(-0.5);
    expect(refraction, greaterThan(0.3));
    expect(refraction, lessThan(0.8));
    expect(SkyMath.refraction(80), lessThan(0.01));
  });
}
