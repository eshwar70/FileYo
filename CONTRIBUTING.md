# Contributing

Start from the [build guide](docs/BUILD.md). Use a topic branch and a small, reviewable change. Preserve upstream notices and state the origin, revision, license and reproducible build steps for new dependencies.

Run the [JVM and isolated Android suites](README.md#build-and-test) and relevant [fixtures](checks/files.py). Include exact commands and report failures separately. Distinguish host tests from device tests. Use synthetic files and a disposable test installation. Test saving, closing and reopening affected formats and denied writes before requesting review.

Leave credentials, signed packages, mapping files, private data, local SDK paths, caches and generated engines out of Git. Never distribute a debug-signed update. Use the [private reporting route](SECURITY.md) for vulnerabilities.
