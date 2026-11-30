import 'dart:math' as math;

// ignore: deprecated_member_use
import 'package:flutter/material.dart';

import 'models.dart';
import 'sky_math.dart';

/// Palette for one theme at night and in full daylight.
class _Palette {
  const _Palette({
    required this.nightTop,
    required this.nightHorizon,
    required this.dayTop,
    required this.dayHorizon,
    required this.ground,
    required this.accent,
    required this.starOpacity,
  });

  final Color nightTop;
  final Color nightHorizon;
  final Color dayTop;
  final Color dayHorizon;
  final Color ground;
  final Color accent;
  final double starOpacity;
}

const Map<SkyTheme, _Palette> _palettes = <SkyTheme, _Palette>{
  SkyTheme.realistic: _Palette(
    nightTop: Color(0xFF040814),
    nightHorizon: Color(0xFF10213C),
    dayTop: Color(0xFF0B3D91),
    dayHorizon: Color(0xFF8EC5E8),
    ground: Color(0xFF050A13),
    accent: Color(0xFF9FC7FF),
    starOpacity: 0.95,
  ),
  SkyTheme.deepNight: _Palette(
    nightTop: Color(0xFF01030C),
    nightHorizon: Color(0xFF0A1030),
    dayTop: Color(0xFF12234A),
    dayHorizon: Color(0xFF43608C),
    ground: Color(0xFF010208),
    accent: Color(0xFFB7A8FF),
    starOpacity: 1.0,
  ),
  SkyTheme.vivid: _Palette(
    nightTop: Color(0xFF12042E),
    nightHorizon: Color(0xFF481364),
    dayTop: Color(0xFF1D4FB8),
    dayHorizon: Color(0xFFFF9A62),
    ground: Color(0xFF160725),
    accent: Color(0xFFFFD28A),
    starOpacity: 0.9,
  ),
};

Color _blend(Color a, Color b, double t) =>
    Color.lerp(a, b, t.clamp(0.0, 1.0))!;

/// Paints the same sky the native live wallpaper renders, using the Dart
/// mirror of the engine's astronomy math plus the bundled star catalogue.
class SkyPainter extends CustomPainter {
  const SkyPainter({
    required this.time,
    required this.latitude,
    required this.longitude,
    required this.theme,
    required this.parallaxEnabled,
    required this.stars,
  });

  final DateTime time;
  final double latitude;
  final double longitude;
  final SkyTheme theme;
  final bool parallaxEnabled;
  final List<Star> stars;

  @override
  void paint(Canvas canvas, Size size) {
    final w = size.width;
    final h = size.height;
    final jd = SkyMath.julianDate(time.toUtc());
    final sunEq = SkyMath.sun(jd);
    final sun = SkyMath.horizontal(jd, latitude, longitude, sunEq);
    final moonInfo = SkyMath.moonInfo(
      jd,
      latitude: latitude,
      longitude: longitude,
    );
    final moon = SkyMath.horizontal(
      jd,
      latitude,
      longitude,
      moonInfo.equatorial,
    );
    final palette = _palettes[theme] ?? _palettes[SkyTheme.realistic]!;

    // Daylight ramps from -6 deg (civil twilight) to +6 deg.
    final daylight = ((sun.altitude + 6.0) / 12.0).clamp(0.0, 1.0).toDouble();
    final top = _blend(palette.nightTop, palette.dayTop, daylight);
    final horizon = _blend(palette.nightHorizon, palette.dayHorizon, daylight);
    canvas.drawRect(
      Rect.fromLTWH(0, 0, w, h),
      Paint()
        ..shader = LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: <Color>[top, horizon],
        ).createShader(Rect.fromLTWH(0, 0, w, h)),
    );

    final skyHeight = h * 0.82;
    final starAlpha = palette.starOpacity * (1 - daylight) * 0.95;
    if (starAlpha > 0.02) {
      final lst = SkyMath.localSiderealTime(jd, longitude);
      final parallaxShift = parallaxEnabled ? 7.0 * math.sin(_rad(lst)) : 0.0;
      final starPaint = Paint()..style = PaintingStyle.fill;
      for (final star in stars) {
        if (star.magnitude > 6.2) continue;
        final horizontal = SkyMath.horizontal(
          jd,
          latitude,
          longitude,
          Equatorial(star.rightAscension, star.declination),
        );
        if (horizontal.altitude <= 0) continue;
        final altitudeFade = (horizontal.altitude / 8.0)
            .clamp(0.0, 1.0)
            .toDouble();
        final brightness =
            (6.2 - star.magnitude) / 7.6 * starAlpha * altitudeFade;
        if (brightness < 0.02) continue;
        final radius = star.magnitude < 1.5 ? 1.9 : 1.0;
        starPaint.color = Color.fromARGB(
          (brightness * 255).round().clamp(0, 255),
          236,
          240,
          255,
        );
        final x = (horizontal.azimuth / 360.0) * w + parallaxShift;
        final y = skyHeight * (1 - horizontal.altitude / 90.0);
        canvas.drawCircle(Offset(x, y), radius, starPaint);
      }
    }

    // Simplified planetary dots (the native engine uses the same JPL elements).
    for (final entry in SkyMath.planets.entries) {
      if (entry.key == 'earth') continue;
      final eq = SkyMath.planet(entry.key, jd);
      if (eq == null) continue;
      final position = SkyMath.horizontal(jd, latitude, longitude, eq);
      if (position.altitude < 0) continue;
      final x = (position.azimuth / 360.0) * w;
      final y = skyHeight * (1 - position.altitude / 90.0);
      final color = switch (entry.key) {
        'mercury' => const Color(0xFFC6B7A6),
        'venus' => const Color(0xFFFFE0A3),
        'mars' => const Color(0xFFFF8066),
        'jupiter' => const Color(0xFFE8C79A),
        _ => const Color(0xFFE7DCA8),
      };
      canvas.drawCircle(
        Offset(x, y),
        3.2,
        Paint()
          ..color = color.withValues(
            alpha: (1 - daylight * 0.8).clamp(0.2, 1.0).toDouble(),
          )
          ..style = PaintingStyle.fill,
      );
    }

    if (sun.altitude > -7) {
      final x = (sun.azimuth / 360.0) * w;
      final y = skyHeight * (1 - math.max(sun.altitude, 0) / 90.0);
      final center = Offset(x, y);
      final glowRadius = 28.0 + 34.0 * daylight;
      canvas.drawCircle(
        center,
        glowRadius,
        Paint()
          ..shader = RadialGradient(
            colors: <Color>[
              Color(0xFFFFF1B0).withValues(alpha: 0.55),
              Color(0xFFFFE08A).withValues(alpha: 0.0),
            ],
          ).createShader(Rect.fromCircle(center: center, radius: glowRadius)),
      );
      canvas.drawCircle(center, 11, Paint()..color = const Color(0xFFFFF3C4));
      _drawLabel(canvas, 'Sun', center.translate(0, -24), palette.accent);
    }

    if (moon.altitude > -4) {
      final x = (moon.azimuth / 360.0) * w;
      final y = skyHeight * (1 - math.max(moon.altitude, 0) / 90.0);
      final center = Offset(x, y);
      canvas.drawCircle(
        center,
        14,
        Paint()..color = const Color(0xFF39445E).withValues(alpha: 0.75),
      );
      canvas.save();
      canvas.translate(center.dx, center.dy);
      canvas.rotate(_rad(moonInfo.brightLimbAngle));
      final illuminated = moonInfo.illuminated.clamp(0.0, 1.0);
      canvas.drawCircle(
        Offset(14 * (1 - 2 * illuminated), 0),
        14 * (0.4 + 0.6 * illuminated),
        Paint()..color = const Color(0xFFF7F2DE),
      );
      canvas.restore();
      _drawLabel(canvas, 'Moon', center.translate(0, -26), palette.accent);
    }

    // Ground silhouette and horizon line.
    canvas.drawRect(
      Rect.fromLTWH(0, skyHeight, w, h - skyHeight),
      Paint()..color = palette.ground,
    );
    canvas.drawLine(
      Offset(0, skyHeight),
      Offset(w, skyHeight),
      Paint()
        ..color = palette.accent.withValues(alpha: 0.35)
        ..strokeWidth = 1,
    );
  }

  @override
  bool shouldRepaint(covariant SkyPainter oldDelegate) {
    return oldDelegate.time != time ||
        oldDelegate.latitude != latitude ||
        oldDelegate.longitude != longitude ||
        oldDelegate.theme != theme ||
        oldDelegate.parallaxEnabled != parallaxEnabled ||
        oldDelegate.stars.length != stars.length;
  }

  static double _rad(double degrees) => degrees * math.pi / 180.0;

  static void _drawLabel(Canvas canvas, String text, Offset at, Color color) {
    final painter = TextPainter(
      text: TextSpan(
        text: text,
        style: TextStyle(
          color: color,
          fontSize: 11,
          fontWeight: FontWeight.w600,
        ),
      ),
      textDirection: TextDirection.ltr,
    )..layout();
    painter.paint(canvas, at - Offset(painter.width / 2, 0));
  }
}
