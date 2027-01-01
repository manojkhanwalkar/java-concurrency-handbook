# Departures from the specs

| Spec says | What we do | Reason |
|---|---|---|
| Create the repository as private (SPEC.md) | Public from the first commit, Apache-2.0 | Owner's decision |
| Commit and push each phase; Volume 2 on one `volume-2` branch (both specs) | One reviewed pull request per batch of examples, squash-merged | Smaller reviews; owner's standing process |
| Volume 2: open a pull request and leave the merge to the owner | Merge when checks and review pass | Owner's standing approval |
| CI runs `./mvnw -q verify` on every push and pull request (SPEC.md) | A pull request tests only the units its diff affects, with 95% line coverage per package; `main` runs the full verify, and so does a nightly on x86-64 and ARM | Examples are independent; faster checks |
