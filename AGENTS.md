# Repository Guidelines
Guide for Android developers building the jewelry POS and inventory app; focus every change on fast checkout, accurate stock sync, and insights. Stick to Java-based packages only. Never assume context—inspect existing classes/layouts and use vetted Java/XML resources before suggesting changes. The app is a client of the Ajay ERP (repo `ajay-erp`): products, stock, rates, customers and invoices live in the ERP and are reached only through its API. There is no Firebase or Google Drive.

## Project Structure & Module Organization
The repository centers on the `app` module with Gradle config (`app/build.gradle`) and sources. Application code lives in `app/src/main/java/com/kriyaniti/Expense`, grouped by feature folders (`fragment`, `adapter`, `billing`, `database`) to keep responsibilities isolated. Everything that talks to the ERP sits in `erp/`; `Pricing.java` there must stay identical to the ERP's `packages/shared/src/pricing.ts`. Android resources are under `app/src/main/res`; keep gemstone/product assets in `drawable` and layouts in `layout`. Tests mirror code: host-side in `app/src/test`, instrumented in `app/src/androidTest`.

## Build, Test, and Development Commands
- `./gradlew assembleDebug` – build a debug APK for demos.
- `./gradlew clean assembleRelease` – wipe outputs and create the signed release bundle.
- `./gradlew testDebugUnitTest` – run host-side JUnit tests.
- `./gradlew connectedDebugAndroidTest` – run Espresso/Instrumentation suites on a device or emulator.
- `./gradlew lint` – run Android Lint (and Detekt if applied) to catch style issues.

## Coding Style & Naming Conventions
The codebase is Java-only; use Android Studio defaults with 4-space indents and brace-on-same-line placement. Use PascalCase for Activities/Fragments/Adapters (`ProductDetailFragment`), camelCase for fields and methods, and SCREAMING_SNAKE_CASE for constants. Resource names stay lowercase_snake_case (`fragment_dashboard.xml`, `ic_cart_black.xml`). Favor AndroidX APIs, Glide for media, and avoid Kotlin-only dependencies.
Always follow Google's Android development guidelines when adding or modifying code, including official AndroidX best practices, architecture recommendations, performance guidance, and security recommendations.

## Testing Guidelines
Write host-side unit tests with JUnit4 in mirroring packages under `app/src/test/java`. Instrumented flows (checkout, barcode scanning, ERP sync) need Espresso or Robolectric coverage in `app/src/androidTest/java`. Name tests after the behavior under verification (`saveCustomer_returnsId`) and never merge failing pipelines.

## Commit & Pull Request Guidelines
Commits typically follow a `<dd>-<mm>-<yy>: <short action>` format (`17-1-26: Silver toggle functionality working`). Keep messages imperative, scoped to one logical change, and reference tickets where possible. Pull requests must describe motivation, implementation notes, and manual verification steps; attach screenshots or screen recordings for UI updates and mention any feature flags or configs touched.

## Security & Configuration Tips
Never commit private keystores or API secrets—store them in local Gradle properties. Test against a test copy of the ERP with a test user, never the live shop. Lock devices with encrypted storage and rotate keys tied to payments or high-value stock moves.
