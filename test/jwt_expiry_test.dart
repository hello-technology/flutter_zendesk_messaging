import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:zendesk_messaging/src/jwt_expiry.dart';

String jwtWithClaims(Map<String, Object?> claims) {
  String encode(Object value) =>
      base64Url.encode(utf8.encode(jsonEncode(value))).replaceAll('=', '');
  return '${encode({'alg': 'HS256'})}.${encode(claims)}.signature';
}

void main() {
  final now = DateTime.utc(2026, 12, 8, 12);
  final nowSeconds = now.millisecondsSinceEpoch ~/ 1000;

  test('a token whose exp has passed is expired', () {
    expect(isJwtExpired(jwtWithClaims({'exp': nowSeconds - 1}), now), isTrue);
  });

  test('a token that expires exactly now is expired', () {
    expect(isJwtExpired(jwtWithClaims({'exp': nowSeconds}), now), isTrue);
  });

  test('a token that expires later is not expired', () {
    expect(isJwtExpired(jwtWithClaims({'exp': nowSeconds + 60}), now), isFalse);
  });

  test('a token without exp is not reported as expired', () {
    expect(isJwtExpired(jwtWithClaims({'external_id': '42'}), now), isFalse);
  });

  for (final malformed in ['', 'not-a-jwt', 'a.b', 'a.!!!.c']) {
    test('a malformed token "$malformed" is not reported as expired', () {
      expect(isJwtExpired(malformed, now), isFalse);
    });
  }
}
