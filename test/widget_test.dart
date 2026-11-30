// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';

import 'package:akash/main.dart';
import 'package:akash/models.dart';
import 'package:akash/sky_painter.dart';

void main() {
  const channel = MethodChannel(SettingsChannel.channelName);
  late Map<String, dynamic> nativeSettings;
  late List<Map<String, dynamic>> saved;
  late List<String> calledMethods;

  setUp(() {
    nativeSettings = <String, dynamic>{};
    saved = <Map<String, dynamic>>[];
    calledMethods = <String>[];
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          calledMethods.add(call.method);
          switch (call.method) {
            case SettingsChannel.getSettingsMethod:
              return nativeSettings.isEmpty ? null : nativeSettings;
            case SettingsChannel.saveSettingsMethod:
              saved.add(Map<String, dynamic>.from(call.arguments as Map));
              return null;
            case SettingsChannel.setWallpaperMethod:
              return null;
            default:
              return null;
          }
        });
  });

  tearDown(() {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null);
  });

  testWidgets('renders the English Astronomical UI with bundled stars', (
    tester,
  ) async {
    await tester.pumpWidget(const AkashApp());
    await tester.pump();
    await tester.pump();

    expect(find.text('Akash'), findsOneWidget);
    expect(find.text('Use device location'), findsOneWidget);
    expect(find.text('Parallax effect'), findsOneWidget);
    expect(find.text('Realistic'), findsOneWidget);
    expect(find.text('Deep night'), findsOneWidget);
    expect(find.text('Vivid'), findsOneWidget);
    expect(find.text('Time offset'), findsOneWidget);
    expect(find.text('Set as wallpaper'), findsOneWidget);
    expect(find.byKey(const Key('sky-preview')), findsOneWidget);
  });

  testWidgets('restores native settings and applies wallpaper', (tester) async {
    nativeSettings = <String, dynamic>{
      'latitude': 59.9139,
      'longitude': 10.7522,
      'useDeviceLocation': false,
      'parallaxEnabled': false,
      'theme': 'vivid',
      'timeOffsetHours': 6.5,
    };
    await tester.pumpWidget(const AkashApp());
    await tester.pump();
    await tester.pump();

    expect(calledMethods, contains(SettingsChannel.getSettingsMethod));
    expect(tester.widget<Slider>(find.byType(Slider)).value, 6.5);
    expect(find.text('UTC +6.5 h'), findsWidgets);

    await tester.tap(find.text('Set as wallpaper'));
    await tester.pump();
    expect(calledMethods, contains(SettingsChannel.setWallpaperMethod));
    expect(find.text('Akash was applied as your wallpaper.'), findsOneWidget);
  });

  testWidgets('manual coordinates are saved through the settings channel', (
    tester,
  ) async {
    await tester.pumpWidget(const AkashApp());
    await tester.pump();

    final fields = find.byType(TextField);
    expect(fields, findsNWidgets(2));
    await tester.enterText(fields.first, '40.5');
    await tester.pump();
    expect(saved.isNotEmpty, isTrue);
    expect(saved.last['latitude'], 40.5);

    await tester.enterText(fields.last, 'not a number');
    await tester.pump();
    expect(saved.last['longitude'], AppSettings.defaults.longitude);
  });

  testWidgets('live preview time follows the debug offset', (tester) async {
    final base = DateTime.utc(2026, 1, 15, 12);
    final settings = AppSettings.defaults;

    await tester.pumpWidget(
      MaterialApp(
        home: SkyPreview(settings: settings, stars: const <Star>[], now: base),
      ),
    );
    final before =
        (tester
                    .widget<CustomPaint>(find.byKey(const Key('sky-preview')))
                    .painter!
                as SkyPainter)
            .time;

    await tester.pumpWidget(
      MaterialApp(
        home: SkyPreview(
          settings: settings.copyWith(timeOffsetHours: 6),
          stars: const <Star>[],
          now: base,
        ),
      ),
    );
    final after =
        (tester
                    .widget<CustomPaint>(find.byKey(const Key('sky-preview')))
                    .painter!
                as SkyPainter)
            .time;

    expect(after.difference(before), const Duration(hours: 6));
  });
}
