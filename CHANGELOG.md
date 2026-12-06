# Changelog

All notable changes to this project are documented here.
The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and the project aims to follow
[Semantic Versioning](https://semver.org/) once it reaches 1.0.

## [Unreleased]

## [0.2.0] - 2026-12-05

### Added

- Optional `ReservationQuotaGuard` / `QuotaReservation` API to associate each provider call with its own quota refund.

### Changed

- **Behaviour change (reason for 0.2.0 instead of 0.1.3):** `ConfiguredQuotaGuard.settle(provider, Charge.NO)` no
  longer gives a unit back, so direct `tryReserve` / `settle` callers keep free answers counted. Use
  `reserve(provider)` and settle the returned `QuotaReservation` to refund free calls. The reservation API is additive.
- Dependencies: Spring Boot 4.1.1 → 4.2.0 (starter BOM), Gson 2.14.0 → 2.15.0 (`provider-common`), Lettuce
  7.8.0.RELEASE → 7.9.0.RELEASE (`store-redis`). Build only: Gradle 9.8.1 → 9.9.2, Spotless 8.10.4 → 8.12.0,
  Dokka 2.2.0 → 2.3.0.
- `slipverify-provider-easyslip` and `slipverify-provider-slipok` expose `slipverify-provider-common` as an API
  dependency (compile scope in the POM), because their public constructors take `ProviderHttp`.
- **Behaviour changes to check when upgrading from 0.1.2** (details under Fixed): receiver-name matching is stricter
  and compares by code point (English titles only as whole words, NFC normalisation, names with an unpaired
  surrogate never match); provider API keys with a character above U+00FE or a control character are refused when the
  config is built; SlipOK `branchId` accepts only ASCII letters, digits, `-` and `_`; a malformed SlipOK quota answer
  gives `null` instead of a number; the example endpoint's size limit now follows `spring.mvc.servlet.path`.

### Fixed

- Preserve Thai combining vowels and tone marks when comparing receiver names, so distinct names cannot collapse.
- Settle built-in quota receipts only against their original minute and billing period, including out-of-order calls.
  `SlipVerifier` refunds free calls accurately. Direct legacy `ConfiguredQuotaGuard.tryReserve` / provider-only
  `settle` calls now conservatively retain attempts, including free answers; use `reserve` and settle its receipt
  for refunds. Existing custom `QuotaGuard` implementations remain source and binary compatible.
- Back off Micrometer defaults when the application supplies its own `SlipMetrics` bean.
- Enforce HTTP request deadlines through response-body completion and cancel stalled subscriptions on JDK 11+.
- Reject malformed comma grouping in provider amount strings instead of silently changing the monetary value.
- Read EasySlip proxy-only receiving identifiers, while preferring bank accounts when both are returned. The
  existing untyped receiver suffix rule also applies to proxy identifiers; bank and proxy suffixes are not interchangeable.
- Reject impossible billing dates instead of silently clamping them to a different cutoff day.
- Strip English titles (`Mr`, `Mrs`, `Ms`, `Miss`) from receiver names only as whole words: the title must be followed
  by the end of the name, a space or any punctuation (`Mr.`, `Mr,`, `Ms-`), so names such as "Missy" or "Msomething"
  keep their letters and a title-only rule such as `Mr,` no longer matches names containing "mr". Thai titles are
  unchanged.
- Order the starter after Spring Boot 4's metrics auto-configuration
  (`org.springframework.boot.micrometer.metrics.autoconfigure`), so `MicrometerSlipMetrics` binds to the
  auto-configured `MeterRegistry` instead of silently falling back to no-op metrics.
- Reject provider API keys that cannot be sent in an HTTP header (line breaks, control characters, characters above
  U+00FE) when the config is built, without quoting the key. The rule stops at U+00FE because JDK 11 refuses U+00FF
  while later JDKs accept it, so a key is accepted or refused the same way on every supported JDK. Before, every
  request failed with the JDK's error, which quoted the key. A refused secret header never echoes its value.
- SlipOK: an undocumented error code on an HTTP 5xx is `UNAVAILABLE` (next provider) instead of a rejection that
  stopped the fallback chain.
- SlipOK: an explicit `data.success: false` on HTTP 200 is no longer accepted as a confirmation; a missing flag is
  still accepted.
- EasySlip: with `checkDuplicate` on, an answer without a boolean `data.isDuplicate` is `UNAVAILABLE` instead of
  being read as "not a duplicate".
- `ConfiguredQuotaGuard` moves to a new minute or billing round only forwards, so a clock stepping back cannot reset
  the counts.
- Starter: `slipverify.web.enabled=true` with `slipverify.enabled=false` no longer fails startup; the example endpoint
  and its size limit are registered only when a `SlipVerificationService` bean exists.
- README: `BillingCycle` without a zone uses UTC (a 07:00 Bangkok reset); fallback rules now describe SlipOK's body
  codes, including `1009`.
- Compare receiver names after Unicode NFC normalisation, so a precomposed and a decomposed accent, or Thai marks
  typed in a different order, are the same name. Normalisation runs after lowercasing, so names that differ only
  in case still match. A decomposed accent no longer matches the unaccented spelling.
- A slip that one provider cannot check while another provider is capped is `ERROR` with `QUOTA_CAPPED` (was
  `UNVERIFIED`): the capped provider could have checked it. Without a cap the status is unchanged.
- Settle a quota reservation (as `Charge.UNKNOWN`) also when a provider throws an `Error` or a checked exception;
  the provider's throwable still propagates, and a settlement failure is attached to it as suppressed instead of
  replacing it.
- `ProviderHttp.send` no longer throws when the `HttpClient` refuses a request synchronously; it reports
  `PROVIDER_ERROR` without quoting the exception message.
- SlipOK `quota()`: a count that is fractional or does not fit an `Int` gives `null` instead of a truncated or
  wrapped number.
- `image-zxing`: find inverted (light-on-dark) QR codes. The `ALSO_INVERTED` hint had no effect with the QR readers
  used; a short inverted pass now runs only after every normal variant failed.
- `image-zxing`: a very long `decodeTimeout` no longer overflows, and a sub-millisecond one is kept in nanoseconds.
- `store-redis`: a TTL under 1 ms is sent as `PX 1` instead of `PX 0`, which Redis rejects.
- `examples/spring-boot`: the tests blank both provider keys, so a developer's `EASYSLIP_API_KEY` cannot turn them
  into paid calls.
- Release workflow: re-running it after a partial failure leaves an existing GitHub release unchanged instead of
  failing.
- Docs: README states the free-answer (`Charge.NO`) rules per provider (every EasySlip request counts), Spring Boot
  4.2, the modules the Kotlin and plain-Java quick starts need, the 0.2.0 reservation API and the
  store-redis 60% coverage gate; the PR template lists `core`'s real runtime dependencies.
- Receiver names are compared by code point and only separators, punctuation, symbols and invisible characters are
  dropped; the title boundary and the three-letter minimum for a partial provider name count code points too, and
  a name with an unpaired surrogate never matches.
  Before, letters outside the BMP (for example CJK Extension B) and letters the running JDK did not know
  (JDK 11 lacks Unicode 11+) were deleted, so two different names could match.
- Starter: the example endpoint's size limit also applies when `spring.mvc.servlet.path` is set. Before, the filter
  pattern ignored the servlet path, so `/api/slips/verify` read bodies of any size.
- `ProviderHttp.send` returns `PROVIDER_ERROR` when the client's response future is cancelled, instead of throwing
  `CancellationException`.
- SlipOK `quota()`: an `overQuota` or `specialQuota` that is present but not a number gives `null` instead of 0.
- SlipOK: `branchId` must be ASCII letters, digits, `-` or `_`. Before, any Unicode letter or digit was accepted, and
  which ones depended on the JDK version.

## [0.1.2] - 2026-10-13

### Changed

- **Maven group renamed** from `io.github.sunjirapath` to `io.github.sunjirapath.slipverify`; artifact ids are unchanged. Java/Kotlin package names are unchanged. 0.1.1 remains on Maven Central under the old group.

## [0.1.1] - 2026-10-13

### Added

- `slipverify.<provider>.bill-cutoff` (day of month or next billing date) and `limit.max-per-cycle` /
  `limit.max-per-minute` per provider, enforced by the new `ConfiguredQuotaGuard`, `BillingCycle` and `ProviderLimit`.
- `slipverify.slipok.url` accepts the full endpoint including the branch id.
- `slipverify.bill-zone` (default `Asia/Bangkok`).

### Changed

- **Breaking for the starter:** `slipverify-spring-boot-starter` now targets Spring Boot 4.1 (was 3.5). Spring Boot 3
  applications should use `slipverify-core` and a provider module directly.

### Fixed

- Reject nonpositive provider-confirmed amounts before duplicate marking.
- Isolate metrics callback failures from verification and provider fallback.
- Fail startup for unknown duplicate-store settings instead of falling back to memory.
- Shut down owned Redis clients on connection failure and when connection close fails.
- Verify starter behavior with optional provider, Redis, Micrometer and web integrations absent.
- Pin the Gradle distribution checksum and enable native SHA-256 dependency verification.
- Update README compatibility/security badges and clarify unpublished artifact status.

- Require provider-confirmed transfer identity to match the submitted QR before accepting or marking a slip;
  missing references fail closed, and mismatches return `TRANSACTION_MISMATCH`.
- Bound image scans to four workers and eight queued jobs per JVM (`IMAGE_PROCESSING_BUSY` on saturation), remove
  cancelled queued work, and cap all image variants before allocation.
- Cancel provider response downloads above 2,000,000 bytes, including chunked responses.
- Throttle large in-memory duplicate-store cleanup to once per minute while preserving atomic expiry checks.
- Keep Spring starter tests on Java 17+ in the Java 11 CI matrix entry.
- Reject provider timestamps more than two minutes in the future (`TIME_IN_FUTURE`), independently of `maxAge`.
- Synchronize English/Thai release and support documentation; document atomic order credit and durable transfer
  uniqueness in `docs/PAYMENT_ACCEPTANCE.md`.

## [0.1.0] - 2026-10-13

First release.

### Added

- `core`: `SlipVerifier` (builder, Java-friendly), `SlipRequest`, `SlipVerificationResult`, `ReasonCode`,
  `ReceiverRule` (tolerant of masked accounts and partial Thai/English names), `SlipProvider`, `QrExtractor`,
  `DuplicateStore` and an in-memory implementation. Offline parsing through promptparse-jvm with `CRC_AUTOFIXED`
  reporting. An offline parse never yields `VALID`. Duplicate store failures fail closed (`DUPLICATE_STORE_ERROR`).
- `image-zxing`: base64 (raw, data URL, whitespace, URL-safe) → PNG/JPEG → slip QR. Limits on encoded size, pixel
  dimensions (read from the header) and time; multi-QR handling that prefers the slip QR over promo QRs; retries with
  downscale, upscale, contrast, crops and rotations. HEIC and WebP are refused with `UNSUPPORTED_IMAGE_FORMAT`.
- `provider-common`, `provider-easyslip` (bank slips by payload, TrueMoney by image), `provider-slipok` (bank slips
  by payload).
- `store-redis`: `SET NX PX` duplicate store on Lettuce.
- `spring-boot-starter`: auto-configuration, `slipverify.*` properties, provider fallback chain with ordering,
  Micrometer metrics, opt-in example REST controller with a request-size limit and generic error bodies.
- Spending and duplicate controls for callers that pay per lookup (found while adopting the library in a POS):
  - `KnownSlips` (`SlipVerifier.Builder.knownSlips`): the caller's own records are consulted after the offline parse
    and **before any provider**, so a re-scanned slip is refused (`INVALID` + `DUPLICATE`) without a billed call. A
    failing lookup fails closed (`ERROR` + `DUPLICATE_STORE_ERROR`).
  - `QuotaGuard` (`SlipVerifier.Builder.quotaGuard`): `tryReserve` before each provider call and `settle` afterwards
    with the provider's reported `Charge` (`YES` / `NO` / `UNKNOWN`). A refused reservation skips that provider
    (`QUOTA_CAPPED`, status `ERROR` when nobody could be asked); a guard that throws counts as "cap reached".
  - `ProviderOutcome.charge`. `provider-slipok` reports it from the SlipOK guide v1.13 quota rules: confirmed slips
    and amount/receiver mismatches are `YES`; not-found, bank outage, pending, auth, package and input errors,
    repeats (with `log`) and refused connections are `NO`; timeouts, 5xx and unknown codes are `UNKNOWN`.
  - `ProviderHttp`/`HttpResult.notSent` marks requests that provably never left (connection refused, connect timeout).
  - The Spring Boot starter picks up `KnownSlips` and `QuotaGuard` beans.
  - `SlipOkProvider.quota()` reads the package quota (`remaining`, `overQuota`, `endDate`) so a cap can follow the
    provider's own billing period; it never throws and returns `null` on any failure.
- `examples`: plain Java and Spring Boot demos.
- Build and CI: Gradle KTS + version catalog, explicit API, binary-compatibility validator, Kover (90% gate), detekt,
  Spotless, CI matrix on JDK 11/17/21/25, CodeQL, tag-triggered release workflow.

### Fixed

- `gradlew` and the release scripts are executable in git (CI failed with exit code 126 on Linux).

[Unreleased]: https://github.com/sunJirapath/slipverify-jvm/compare/v0.2.0...HEAD
[0.2.0]: https://github.com/sunJirapath/slipverify-jvm/compare/v0.1.2...v0.2.0
[0.1.2]: https://github.com/sunJirapath/slipverify-jvm/compare/v0.1.1...v0.1.2
[0.1.1]: https://github.com/sunJirapath/slipverify-jvm/releases/tag/v0.1.1
