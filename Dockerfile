# One command, end to end: `docker build -t voiceguard . && docker run --rm voiceguard`
# The default run executes the test suite, audits 2,000 sample calls (with duplicate deliveries), verifies the
# hash-chained audit log, runs the evaluation and exits. `docker run --rm -p 127.0.0.1:8080:8080 voiceguard serve`
# starts the API and reviewer page instead. Base images are pinned by tag and digest (scripts/pin-digests.sh).
FROM eclipse-temurin:21.0.5_11-jdk-jammy@sha256:021c3f5ab987cc52ec7f76e332e2e0c621bc4bf9376eaeff486c12ee9fb83acc AS build
WORKDIR /app
COPY src src
COPY tests tests
RUN mkdir -p out/main out/test \
 && javac --release 21 -d out/main $(find src -name '*.java') \
 && javac --release 21 -d out/test -cp out/main $(find tests -name '*.java')

FROM eclipse-temurin:21.0.5_11-jre-jammy@sha256:ebeb51a2a147be42b7d42342fecbeb2d9cb764f7742054024ac9a17bc1c8a21b
WORKDIR /app
COPY --from=build /app/out out
# src is read by the held-out and sealed-set guard tests (rule code must not reference test data).
COPY src src
COPY policy policy
COPY model model
COPY data data
COPY scripts/container-run.sh scripts/container-run.sh
# Strip Windows line endings in case the repository was checked out with CRLF.
RUN sed -i 's/\r$//' scripts/container-run.sh \
 && useradd --system --no-create-home vg && mkdir run && chown vg run
USER vg
ENV VG_HOST=0.0.0.0 VG_PORT=8080
EXPOSE 8080
ENTRYPOINT ["sh", "scripts/container-run.sh"]
