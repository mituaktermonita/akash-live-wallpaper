import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:akash/models.dart';

void main() {
  test('bundled star catalogue is valid and countable', () {
    final decoded = jsonDecode(
      File('assets/stars.json').readAsStringSync(),
    ) as Map<String, dynamic>;
    final entries = decoded['stars'] as List<dynamic>;
    final stars = entries
        .whereType<Map<String, dynamic>>()
        .map(Star.fromJson)
        .toList(growable: false);
    expect(stars.length, decoded['count']);
    expect(stars.length, 6000);
    expect(stars.first.declination, lessThanOrEqualTo(90));
  });
}
