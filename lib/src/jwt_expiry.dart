import 'dart:convert';

/// Whether [jwt]'s `exp` claim is at or before [now].
///
/// Returns false for a token that cannot be read or has no `exp`, so only a
/// token known to be expired is reported as expired.
bool isJwtExpired(String jwt, DateTime now) {
  final parts = jwt.split('.');
  if (parts.length != 3) {
    return false;
  }
  try {
    final payload =
        utf8.decode(base64Url.decode(base64Url.normalize(parts[1])));
    final claims = jsonDecode(payload);
    final exp = claims is Map ? claims['exp'] : null;
    if (exp is! num) {
      return false;
    }
    final expiresAt = DateTime.fromMillisecondsSinceEpoch(
      exp.toInt() * 1000,
      isUtc: true,
    );
    return !expiresAt.isAfter(now.toUtc());
  } on FormatException {
    return false;
  }
}
