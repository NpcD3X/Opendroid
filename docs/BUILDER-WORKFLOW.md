# Builder Workflow

1. The builder branches from `main` as `build/<short-name>`.
2. The builder makes small, focused commits on that branch.
3. The builder pushes the `build/*` branch to `origin`.
4. The builder opens a pull request against `main`.
5. CI runs the checks on the pull request.
6. A second reviewer audits the change and the CI results.
7. The owner receives the bot's card for the pull request.
8. The owner decides there and merges from that card when satisfied.
9. The builder never merges the pull request.
10. The builder never commits, pushes or opens a pull request directly to `main`.
