SHELL := /bin/bash
JAVA ?= java
JAVAC ?= javac
APP = $(JAVA) -Xmx2g -cp out/main voiceguard.Main
.PHONY: run build test eval calibrate redteam attack load latency serve verify replay docker docker-serve clean heldout-lock sealed-lock sealed2-lock docker-check submission-check
run: test
	$(APP) demo
build:
	rm -rf out && mkdir -p out/main out/test
	$(JAVAC) --release 21 -Xlint:all -d out/main $$(find src -name "*.java")
	$(JAVAC) --release 21 -d out/test -cp out/main $$(find tests -name "*.java")
test: build
	$(JAVA) -cp out/main:out/test voiceguard.TestRunner
eval: build
	$(APP) eval
calibrate: build
	$(APP) calibrate
redteam: build
	$(APP) redteam
attack: build
	$(APP) attack
load: build
	$(APP) load 100000
latency: build
	$(APP) latency
serve: build
	$(APP) serve
verify: build
	$(APP) verify run/demo-audit.log
replay: build
	VG_POLICY=policy/policy-2027.2.yaml $(APP) demo && $(APP) replay run/demo-audit.log policy/policy-2027.3.yaml
# One command, needs only Docker: tests, sample audit, log check and evaluation inside the container, then exit.
docker:
	docker build -t voiceguard . && docker run --rm voiceguard
docker-serve:
	docker build -t voiceguard . && docker run --rm -p 127.0.0.1:8080:8080 voiceguard serve
clean:
	rm -rf out run
heldout-lock: build
	$(APP) heldout-lock
sealed-lock: build
	$(APP) sealed-lock
sealed2-lock: build
	$(APP) sealed2-lock
docker-check:
	bash scripts/docker-check.sh
submission-check:
	bash scripts/check-submission.sh
