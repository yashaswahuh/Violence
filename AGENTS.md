# Workspace Agent Instructions

## Repository Workflow & Git Push Default
- **Separate Dev Repository (`origin`):** We maintain a separate private development repository at `https://github.com/yashaswahuh/Violence-dev.git` (`origin`), with `main` as its default branch.
- **Every Update Goes to Dev First:** Every single update, commit, and in-progress change **must** go to the dev repository (`origin` -> `main`) first. When the user says "push" (without specifying a remote), **always** push to `origin` (`main`).
- **Main / Public Repository (`public`):** The main public repository is `https://github.com/yashaswahuh/Violence.git` (`public`). **Never** push to `public` unless a stable release is ready and the user explicitly asks to push to the main/public repository or publish a release.
