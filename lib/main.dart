import 'dart:async';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:geolocator/geolocator.dart';

import 'models.dart';
import 'sky_math.dart';
import 'sky_painter.dart';

void main() => runApp(const AkashApp());

/// Material 3 entry point. English-only by design.
class AkashApp extends StatelessWidget {
  const AkashApp({super.key, this.channel});

  /// Injectable so widget tests can supply a fake native channel.
  final SettingsChannel? channel;

  @override
  Widget build(BuildContext context) {
    final colorScheme = ColorScheme.fromSeed(
      seedColor: const Color(0xFF7C8CFF),
      brightness: Brightness.dark,
      surface: const Color(0xFF0B1020),
    );
    return MaterialApp(
      title: 'Akash',
      debugShowCheckedModeBanner: false,
      themeMode: ThemeMode.dark,
      theme: ThemeData(
        useMaterial3: true,
        colorScheme: colorScheme,
        scaffoldBackgroundColor: const Color(0xFF070B16),
        appBarTheme: AppBarTheme(
          backgroundColor: const Color(0xFF0A0F1E),
          foregroundColor: colorScheme.onSurface,
          elevation: 0,
          centerTitle: false,
        ),
      ),
      home: AkashHome(channel: channel),
    );
  }
}

class AkashHome extends StatefulWidget {
  const AkashHome({super.key, this.channel});

  final SettingsChannel? channel;

  @override
  State<AkashHome> createState() => _AkashHomeState();
}

class _AkashHomeState extends State<AkashHome> {
  late final SettingsChannel _channel;
  AppSettings _settings = AppSettings.defaults;
  List<Star> _stars = const <Star>[];
  String? _message;
  bool _busy = false;

  final TextEditingController _latitudeController = TextEditingController(
    text: '${AppSettings.defaults.latitude}',
  );
  final TextEditingController _longitudeController = TextEditingController(
    text: '${AppSettings.defaults.longitude}',
  );

  @override
  void initState() {
    super.initState();
    _channel = widget.channel ?? SettingsChannel();
    unawaited(_loadStars());
    unawaited(_loadSettings());
  }

  @override
  void dispose() {
    _latitudeController.dispose();
    _longitudeController.dispose();
    super.dispose();
  }

  Future<void> _loadStars() async {
    try {
      final stars = await StarCatalog.load(rootBundle);
      if (mounted) setState(() => _stars = stars);
    } catch (_) {
      // The preview still draws sun, moon and planets without the catalogue.
    }
  }

  Future<void> _loadSettings() async {
    final map = await _channel.getSettings();
    if (map == null || !mounted) return;
    final restored = AppSettings.fromMap(map);
    setState(() {
      _settings = restored;
      _latitudeController.text = '${restored.latitude}';
      _longitudeController.text = '${restored.longitude}';
    });
  }

  void _update(AppSettings next) {
    setState(() => _settings = next);
    unawaited(_channel.saveSettings(next));
  }

  void _notify(String text) {
    if (!mounted) return;
    setState(() => _message = text);
  }

  Future<void> _toggleDeviceLocation(bool enabled) async {
    if (!enabled) {
      _update(_settings.copyWith(useDeviceLocation: false));
      _notify('Manual coordinates are now in use.');
      return;
    }
    setState(() => _busy = true);
    try {
      var permission = await Geolocator.checkPermission();
      if (permission == LocationPermission.denied) {
        permission = await Geolocator.requestPermission();
      }
      if (permission == LocationPermission.denied ||
          permission == LocationPermission.deniedForever ||
          permission == LocationPermission.unableToDetermine) {
        _notify('Location permission denied. Enter coordinates manually.');
        return;
      }
      // Coarse position is sufficient for a sky preview and saves battery.
      final locationSettings = LocationSettings(accuracy: LocationAccuracy.low);
      final position = await Geolocator.getCurrentPosition(
        locationSettings: locationSettings,
      );
      _update(
        _settings.copyWith(
          latitude: position.latitude,
          longitude: position.longitude,
          useDeviceLocation: true,
        ),
      );
      _notify('Using coarse device location.');
    } catch (error) {
      _notify('Location unavailable: $error');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _setWallpaper() async {
    setState(() => _busy = true);
    try {
      await _channel.setWallpaper();
      _notify('Akash was applied as your wallpaper.');
    } on MissingPluginException {
      _notify('Wallpaper can only be set from the Android app.');
    } catch (error) {
      _notify('Could not set wallpaper: $error');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  void _editCoordinate({required bool latitude, required String value}) {
    final parsed = double.tryParse(value.replaceAll(',', '.').trim());
    if (parsed == null) return;
    if (latitude && (parsed < -90 || parsed > 90)) return;
    if (!latitude && (parsed < -180 || parsed > 180)) return;
    _update(
      latitude
          ? _settings.copyWith(latitude: parsed)
          : _settings.copyWith(longitude: parsed),
    );
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Scaffold(
      appBar: AppBar(
        title: const Text('Akash'),
        actions: [
          IconButton(
            tooltip: 'Refresh location',
            onPressed: _busy
                ? null
                : () => unawaited(_toggleDeviceLocation(true)),
            icon: const Icon(Icons.my_location_outlined),
          ),
        ],
      ),
      body: SafeArea(
        child: SingleChildScrollView(
          padding: const EdgeInsets.fromLTRB(16, 12, 16, 32),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              _PreviewCard(
                settings: _settings,
                stars: _stars,
                busy: _busy,
                onSetWallpaper: _setWallpaper,
              ),
              const SizedBox(height: 16),
              _SettingsCard(
                settings: _settings,
                latitudeController: _latitudeController,
                longitudeController: _longitudeController,
                busy: _busy,
                onDeviceLocationChanged: _toggleDeviceLocation,
                onLatitudeChanged: (value) =>
                    _editCoordinate(latitude: true, value: value),
                onLongitudeChanged: (value) =>
                    _editCoordinate(latitude: false, value: value),
                onThemeChanged: (value) =>
                    _update(_settings.copyWith(theme: value)),
                onParallaxChanged: (value) =>
                    _update(_settings.copyWith(parallaxEnabled: value)),
                onOffsetChanged: (value) =>
                    _update(_settings.copyWith(timeOffsetHours: value)),
              ),
              if (_message != null) ...[
                const SizedBox(height: 14),
                Card(
                  color: theme.colorScheme.secondaryContainer,
                  child: Padding(
                    padding: const EdgeInsets.all(14),
                    child: Text(
                      _message!,
                      style: TextStyle(
                        color: theme.colorScheme.onSecondaryContainer,
                      ),
                    ),
                  ),
                ),
              ],
            ],
          ),
        ),
      ),
    );
  }
}

class _PreviewCard extends StatelessWidget {
  const _PreviewCard({
    required this.settings,
    required this.stars,
    required this.busy,
    required this.onSetWallpaper,
  });

  final AppSettings settings;
  final List<Star> stars;
  final bool busy;
  final Future<void> Function() onSetWallpaper;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Card(
      clipBehavior: Clip.antiAlias,
      child: Padding(
        padding: const EdgeInsets.all(14),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            ClipRRect(
              borderRadius: BorderRadius.circular(18),
              child: SkyPreview(settings: settings, stars: stars),
            ),
            const SizedBox(height: 14),
            _PreviewFacts(settings: settings, starCount: stars.length),
            const SizedBox(height: 14),
            FilledButton.icon(
              onPressed: busy ? null : () => unawaited(onSetWallpaper()),
              icon: const Icon(Icons.wallpaper_outlined),
              label: const Text('Set as wallpaper'),
              style: FilledButton.styleFrom(
                minimumSize: const Size.fromHeight(48),
                shape: RoundedRectangleBorder(
                  borderRadius: BorderRadius.circular(14),
                ),
              ),
            ),
            const SizedBox(height: 8),
            Text(
              'Live preview · repaints every 60 seconds',
              textAlign: TextAlign.center,
              style: theme.textTheme.bodySmall?.copyWith(
                color: theme.colorScheme.onSurfaceVariant,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _PreviewFacts extends StatelessWidget {
  const _PreviewFacts({required this.settings, required this.starCount});

  final AppSettings settings;
  final int starCount;

  @override
  Widget build(BuildContext context) {
    final displayTime = DateTime.now().toUtc().add(
      Duration(minutes: (settings.timeOffsetHours * 60).round()),
    );
    final solar = displayTime.add(
      Duration(minutes: (settings.longitude * 4).round()),
    );
    final solarLabel =
        '${solar.hour.toString().padLeft(2, '0')}:${solar.minute.toString().padLeft(2, '0')}';
    final jd = SkyMath.julianDate(displayTime);
    final moon = SkyMath.moonInfo(
      jd,
      latitude: settings.latitude,
      longitude: settings.longitude,
    );
    final illumination = (moon.illuminated * 100).round();
    return Wrap(
      spacing: 8,
      runSpacing: 8,
      children: [
        _FactChip(icon: Icons.schedule_outlined, label: 'Sky time $solarLabel'),
        _FactChip(
          icon: Icons.dark_mode_outlined,
          label: 'Moon $illumination% lit',
        ),
        _FactChip(icon: Icons.star_border, label: '$starCount stars'),
        _FactChip(
          icon: Icons.tune_outlined,
          label: 'UTC ${formatOffset(settings.timeOffsetHours)}',
        ),
      ],
    );
  }
}

String formatOffset(double hours) {
  final sign = hours < 0 ? '-' : '+';
  final digits = hours == hours.roundToDouble() ? 0 : 1;
  return '$sign${hours.abs().toStringAsFixed(digits)} h';
}

class _FactChip extends StatelessWidget {
  const _FactChip({required this.icon, required this.label});

  final IconData icon;
  final String label;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
      decoration: BoxDecoration(
        color: theme.colorScheme.surfaceContainerHighest.withValues(alpha: 0.5),
        borderRadius: BorderRadius.circular(20),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Icon(icon, size: 15, color: theme.colorScheme.primary),
          const SizedBox(width: 6),
          Text(label, style: theme.textTheme.labelMedium),
        ],
      ),
    );
  }
}

class _SettingsCard extends StatelessWidget {
  const _SettingsCard({
    required this.settings,
    required this.latitudeController,
    required this.longitudeController,
    required this.busy,
    required this.onDeviceLocationChanged,
    required this.onLatitudeChanged,
    required this.onLongitudeChanged,
    required this.onThemeChanged,
    required this.onParallaxChanged,
    required this.onOffsetChanged,
  });

  final AppSettings settings;
  final TextEditingController latitudeController;
  final TextEditingController longitudeController;
  final bool busy;
  final Future<void> Function(bool) onDeviceLocationChanged;
  final ValueChanged<String> onLatitudeChanged;
  final ValueChanged<String> onLongitudeChanged;
  final ValueChanged<SkyTheme> onThemeChanged;
  final ValueChanged<bool> onParallaxChanged;
  final ValueChanged<double> onOffsetChanged;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Card(
      child: Padding(
        padding: const EdgeInsets.fromLTRB(16, 8, 16, 16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            _SectionTitle(icon: Icons.place_outlined, title: 'Location'),
            SwitchListTile(
              value: settings.useDeviceLocation,
              onChanged: busy ? null : onDeviceLocationChanged,
              title: const Text('Use device location'),
              subtitle: const Text('Coarse position, permission required'),
            ),
            Row(
              children: [
                Expanded(
                  child: TextField(
                    controller: latitudeController,
                    keyboardType: const TextInputType.numberWithOptions(
                      signed: true,
                      decimal: true,
                    ),
                    decoration: const InputDecoration(
                      labelText: 'Latitude',
                      border: OutlineInputBorder(),
                    ),
                    onChanged: onLatitudeChanged,
                  ),
                ),
                const SizedBox(width: 12),
                Expanded(
                  child: TextField(
                    controller: longitudeController,
                    keyboardType: const TextInputType.numberWithOptions(
                      signed: true,
                      decimal: true,
                    ),
                    decoration: const InputDecoration(
                      labelText: 'Longitude',
                      border: OutlineInputBorder(),
                    ),
                    onChanged: onLongitudeChanged,
                  ),
                ),
              ],
            ),
            const SizedBox(height: 22),
            _SectionTitle(icon: Icons.palette_outlined, title: 'Appearance'),
            SwitchListTile(
              value: settings.parallaxEnabled,
              onChanged: onParallaxChanged,
              title: const Text('Parallax effect'),
              subtitle: const Text('Subtle drift as the sky rotates'),
            ),
            const SizedBox(height: 4),
            SegmentedButton<SkyTheme>(
              segments: [
                for (final preset in SkyTheme.values)
                  ButtonSegment<SkyTheme>(
                    value: preset,
                    label: Text(preset.label),
                    icon: const Icon(Icons.brightness_2_outlined),
                  ),
              ],
              selected: <SkyTheme>{settings.theme},
              onSelectionChanged: (selected) => onThemeChanged(selected.first),
            ),
            const SizedBox(height: 22),
            _SectionTitle(icon: Icons.bug_report_outlined, title: 'Debug'),
            const ListTile(
              contentPadding: EdgeInsets.zero,
              title: Text('Time offset'),
              subtitle: Text('Preview the sky at another hour'),
            ),
            Slider(
              value: settings.timeOffsetHours.clamp(-12.0, 24.0).toDouble(),
              min: -12,
              max: 24,
              divisions: 72,
              label: formatOffset(settings.timeOffsetHours),
              onChanged: onOffsetChanged,
            ),
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 12),
              child: Align(
                alignment: Alignment.centerLeft,
                child: Text('-12 h', style: theme.textTheme.labelSmall),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _SectionTitle extends StatelessWidget {
  const _SectionTitle({required this.icon, required this.title});

  final IconData icon;
  final String title;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 10),
      child: Row(
        children: [
          Icon(icon, size: 18, color: theme.colorScheme.primary),
          const SizedBox(width: 8),
          Text(title, style: theme.textTheme.titleMedium),
        ],
      ),
    );
  }
}

/// Repaints on debug-offset changes and every 60 seconds while on screen.
class SkyPreview extends StatefulWidget {
  const SkyPreview({
    super.key,
    required this.settings,
    required this.stars,
    this.now,
  });

  final AppSettings settings;
  final List<Star> stars;

  /// Injectable clock used by widget tests.
  final DateTime? now;

  @override
  State<SkyPreview> createState() => _SkyPreviewState();
}

class _SkyPreviewState extends State<SkyPreview> {
  Timer? _timer;
  DateTime _now = DateTime.now();

  @override
  void initState() {
    super.initState();
    _timer = Timer.periodic(const Duration(seconds: 60), (_) {
      if (!mounted) return;
      final route = ModalRoute.of(context);
      if (route != null && !route.isCurrent) return;
      setState(() => _now = DateTime.now());
    });
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final source = widget.now ?? _now;
    final shown = source.toUtc().add(
      Duration(minutes: (widget.settings.timeOffsetHours * 60).round()),
    );
    return AspectRatio(
      aspectRatio: 16 / 9,
      child: CustomPaint(
        key: const Key('sky-preview'),
        painter: SkyPainter(
          time: shown,
          latitude: widget.settings.latitude,
          longitude: widget.settings.longitude,
          theme: widget.settings.theme,
          parallaxEnabled: widget.settings.parallaxEnabled,
          stars: widget.stars,
        ),
      ),
    );
  }
}
