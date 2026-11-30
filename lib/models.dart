import 'dart:convert';

import 'package:flutter/services.dart';

/// Visual presets shared with the native wallpaper engine.
enum SkyTheme {
  realistic('Realistic'),
  deepNight('Deep night'),
  vivid('Vivid');

  const SkyTheme(this.label);
  final String label;

  static SkyTheme fromString(Object? value) {
    if (value is String) {
      for (final theme in SkyTheme.values) {
        if (value.toLowerCase() == theme.name.toLowerCase() ||
            value.toLowerCase() == theme.label.toLowerCase()) {
          return theme;
        }
      }
    }
    return SkyTheme.realistic;
  }
}

/// The exact payload exchanged with MethodChannel('com.mitu.akash/settings').
class AppSettings {
  const AppSettings({
    required this.latitude,
    required this.longitude,
    required this.useDeviceLocation,
    required this.parallaxEnabled,
    required this.theme,
    required this.timeOffsetHours,
  });

  static const AppSettings defaults = AppSettings(
    latitude: 23.8103,
    longitude: 90.4125,
    useDeviceLocation: false,
    parallaxEnabled: true,
    theme: SkyTheme.realistic,
    timeOffsetHours: 0,
  );

  final double latitude;
  final double longitude;
  final bool useDeviceLocation;
  final bool parallaxEnabled;
  final SkyTheme theme;
  final double timeOffsetHours;

  Map<String, dynamic> toMap() => <String, dynamic>{
    'latitude': latitude,
    'longitude': longitude,
    'useDeviceLocation': useDeviceLocation,
    'parallaxEnabled': parallaxEnabled,
    'theme': theme.name,
    'timeOffsetHours': timeOffsetHours,
  };

  factory AppSettings.fromMap(Map<dynamic, dynamic> map) {
    double number(String key, double fallback) {
      final value = map[key];
      if (value is num) return value.toDouble();
      if (value is String) return double.tryParse(value) ?? fallback;
      return fallback;
    }

    bool flag(String key, bool fallback) {
      final value = map[key];
      if (value is bool) return value;
      if (value is String) return value.toLowerCase() == 'true';
      return fallback;
    }

    return AppSettings(
      latitude: number('latitude', defaults.latitude),
      longitude: number('longitude', defaults.longitude),
      useDeviceLocation: flag('useDeviceLocation', defaults.useDeviceLocation),
      parallaxEnabled: flag('parallaxEnabled', defaults.parallaxEnabled),
      theme: SkyTheme.fromString(map['theme']),
      timeOffsetHours: number(
        'timeOffsetHours',
        defaults.timeOffsetHours,
      ).clamp(-12.0, 24.0),
    );
  }

  AppSettings copyWith({
    double? latitude,
    double? longitude,
    bool? useDeviceLocation,
    bool? parallaxEnabled,
    SkyTheme? theme,
    double? timeOffsetHours,
  }) {
    return AppSettings(
      latitude: latitude ?? this.latitude,
      longitude: longitude ?? this.longitude,
      useDeviceLocation: useDeviceLocation ?? this.useDeviceLocation,
      parallaxEnabled: parallaxEnabled ?? this.parallaxEnabled,
      theme: theme ?? this.theme,
      timeOffsetHours: timeOffsetHours ?? this.timeOffsetHours,
    );
  }
}

/// Thin, test-friendly wrapper around the native settings channel.
class SettingsChannel {
  SettingsChannel({MethodChannel? channel})
    : _channel = channel ?? const MethodChannel(channelName);

  static const String channelName = 'com.mitu.akash/settings';
  static const String getSettingsMethod = 'getSettings';
  static const String saveSettingsMethod = 'saveSettings';
  static const String setWallpaperMethod = 'setWallpaper';

  final MethodChannel _channel;

  /// Returns null when the native side is unavailable (e.g. in widget tests).
  Future<Map<String, dynamic>?> getSettings() async {
    try {
      return await _channel.invokeMapMethod<String, dynamic>(getSettingsMethod);
    } on MissingPluginException {
      return null;
    }
  }

  Future<void> saveSettings(AppSettings settings) async {
    try {
      await _channel.invokeMethod<void>(saveSettingsMethod, settings.toMap());
    } on MissingPluginException {
      // Running outside the Android app: keep the in-memory settings only.
    }
  }

  Future<void> setWallpaper() =>
      _channel.invokeMethod<void>(setWallpaperMethod);
}

/// One entry of assets/stars.json (right ascension/declination in degrees).
class Star {
  const Star({
    required this.id,
    required this.name,
    required this.rightAscension,
    required this.declination,
    required this.magnitude,
    required this.spectralClass,
  });

  final String id;
  final String name;
  final double rightAscension;
  final double declination;
  final double magnitude;
  final String spectralClass;

  factory Star.fromJson(Map<String, dynamic> json) => Star(
    id: json['id'] as String? ?? '',
    name: json['name'] as String? ?? '',
    rightAscension: (json['ra'] as num?)?.toDouble() ?? 0,
    declination: (json['dec'] as num?)?.toDouble() ?? 0,
    magnitude: (json['mag'] as num?)?.toDouble() ?? 6,
    spectralClass: json['class'] as String? ?? '',
  );
}

class StarCatalog {
  StarCatalog._();

  static const String assetPath = 'assets/stars.json';

  static Future<List<Star>> load(AssetBundle bundle) async {
    final raw = await bundle.loadString(assetPath);
    final decoded = jsonDecode(raw) as Map<String, dynamic>;
    final entries = decoded['stars'] as List<dynamic>? ?? const <dynamic>[];
    return entries
        .whereType<Map<String, dynamic>>()
        .map(Star.fromJson)
        .toList(growable: false);
  }
}
