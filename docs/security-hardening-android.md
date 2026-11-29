# Security hardening (Android)
- Subscription downloads HTTPS only, redirects same origin only; private subscription requests bypass the app proxy.
- Public mode excludes exact saved private subscription URLs; query/fragment-bearing URLs are not rewritten to mirrors.
- Raw TLS sockets enforce host identity; system CA trust only.
- URL/header redaction for app logs; exception text suppressed. Existing local logs are not erased.
- Public proxies and servers remain untrusted; IP, traffic timing, and destination metadata can be visible to them. Some profiles can opt out of TLS validation. No claim of anonymity.
- Native AAR, APK signing, runtime network traffic and all transitive dependencies require separate verification. No comprehensive network audit logger yet.
