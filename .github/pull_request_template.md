## What and why

<!-- One or two sentences. Name the example(s) touched, e.g. ex12. -->

## Checklist

- [ ] `scripts/ci-local.sh` passes (say what could not run locally)
- [ ] Every behaviour change has a test that fails without it; `scripts/test-example.sh <NN|common>` reports 95% or more
- [ ] Every test has a timeout and none sleeps to guess what another thread has done
- [ ] The example imports only the JDK, `concurrency.common` and its own package
- [ ] Comments follow "Comments and guides" in the spec; the guide matches the final code
- [ ] Any departure from a spec is listed in `DEVIATIONS.md`

## Claims

| Claim in the guide or Javadoc | Test or mutant that backs it |
|---|---|
