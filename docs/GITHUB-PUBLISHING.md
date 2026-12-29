# Publish Food Fenzy on GitHub

Prepared 16 December 2026 for `/home/rishis/Documents/FoodFenzy`. This guide does not create a repository or upload anything. Replace `YOUR_USERNAME` with your GitHub username before executing remote commands.

## 1. Inspection results and publication blockers

The local `.git` directory is empty. `git status` reports “not a git repository”; there is no local index, commit history, branch or remote configuration to inspect. This does **not** establish whether another copy or an existing GitHub repository contains old secrets. No history was rewritten and Git was not initialized during this preparation.

A bounded scan of 84 current source/test/script/document text files found no matches for the checked private-key headers, GitHub token pattern, AWS access-key-ID pattern, concrete Razorpay key IDs or selected personal-email domains. This is not a comprehensive secret audit. Real `.env`, private runtime directories, screenshots, generated learning artifacts, binaries, dependency contents and the old archive were intentionally excluded from that text scan. No secret values were printed. Review the exact staged content before committing.

**Before any source upload:** resolve rights to `frontend/public/images/{sweet,butter,veg,tikka,biryani,paneer}.jpg`. [ASSETS.md](ASSETS.md) records that these six photos came from the original archive without a clear asset licence. Replace them with your own or appropriately licensed images at the same paths, or document permission. Do not assume that a private GitHub repository removes third-party rights obligations. Application images were not changed by this documentation task.

No project-wide licence has been selected. Decide what permissions you want to grant for code you have rights to distribute; do not apply a permissive licence to third-party assets automatically. Review inherited code provenance as well. No README screenshots are included because this task did not approve them for publication.

## 2. What to publish and keep local

| Material | Initial publication decision |
|---|---|
| Backend/frontend authored source, tests, manifests, lockfile, wrapper and Docker files | Include after staged review. Commit `frontend/package-lock.json`; dependency lockfiles support reproducibility. |
| `.env.example`, Compose, operator scripts and CI | Include templates/code, never actual runtime credentials. |
| README and architecture/API/security/deployment/demo/payment/verification/asset guides | Include reviewed text; historical logs/screenshots referenced by old verification notes remain local and are not bundled acceptance artifacts. |
| `docs/learning/README.md` and interview quick-guide Markdown | Include lightweight learning entry points. |
| Other learning Markdown, PDFs, renderers, annotation JSON and coverage files | Keep local initially; larger handbook is explicitly incomplete. Review before a future release asset. |
| `docs/screenshots/` | Keep local. Before adding selected images, inspect pixels for names, emails, licence files, tokens, addresses and browser/terminal details. |
| `.env*` except `.env.example`, `.aws/`, `.codex/`, `.agents/`, `.idea/` | Keep local; may contain secrets or workstation metadata. |
| `.tooling/`, database/account-cleanup backups, uploads, logs, archives and temporary render files | Never include in this publication. Backups can still contain deleted accounts and private documents. |
| `review-source/` and root `AUDIT_REPORT.md` | Keep local as historical material, not current source or a publication-ready audit. |
| `node_modules`, build output, test traces/reports, caches | Keep local; rebuild them from source. |

Ignore rules were extended for these categories. Backend/frontend Docker exclusions now also block local environment files, credentials directories, uploads, backups and logs from their build contexts. Existing `.env` protection and named volumes are unchanged. Ignore rules do not remove already tracked files or historical commits.

## 3. Create the empty GitHub repository

After resolving publication blockers, sign in to GitHub and choose **New repository**:

- Name: **food-fenzy**.
- Description: **Multi-restaurant ordering app with React, Spring Boot, PostgreSQL, role-scoped dashboards and Razorpay Test Mode payments.**
- Visibility: choose **Private** while reviewing; choose **Public** when the reviewed source is ready for recruiter access. A private repository link is not readable by recruiters without access.
- Leave README, `.gitignore` and licence initialization unchecked: local files already provide the first two, and the licence is your decision.

Create the repository, then copy its SSH URL. Follow the official [existing-code import guide](https://docs.github.com/en/migrations/importing-source-code/using-the-command-line-to-import-source-code/adding-locally-hosted-code-to-github), checked 16 December 2026.

## 4. Authenticate without exposing credentials

With GitHub CLI installed, run:

```sh
gh auth login --hostname github.com --git-protocol ssh --web
gh auth status
```

Complete the browser login and SSH-key prompts locally. Upload only a public SSH key; never paste private keys or access tokens into source files, remote URLs or chat. The CLI can detect or offer to create/upload a key for SSH. See the [official authentication command](https://cli.github.com/manual/gh_auth_login). An existing approved SSH setup is also suitable; verify it with `ssh -T git@github.com` and confirm the authenticated account. GitHub's success message can accompany exit status 1 because it does not provide shell access.

## 5. Initialize only this currently uninitialized workspace

In the terminal:

```sh
cd /home/rishis/Documents/FoodFenzy
git rev-parse --show-toplevel
```

At the inspected snapshot this fails because `.git` is empty. If it now succeeds, inspect `git status` and `git remote -v` locally and skip initialization; do not overwrite an existing repository or remote.

For the currently inspected empty state:

```sh
git init -b main
git config user.name "YOUR_DISPLAY_NAME"
git config user.email "YOUR_GITHUB_COMMIT_EMAIL"
```

Use your GitHub-provided noreply commit address if you do not want a personal email in public commits. These configuration commands are repository-local.

Confirm exclusions before staging:

```sh
git check-ignore -v .env .tooling/ .aws/ .codex/ .agents/ .idea/ review-source/ tmp/ docs/screenshots/
git check-ignore -v docs/learning/Food-Fenzy-Code-and-Engineering-Handbook.pdf
git status --short --untracked-files=all
```

The private/large paths should be ignored. `.env.example`, source, lockfile and the two allowed learning Markdown files should remain eligible for publication. Stop if sensitive paths appear unexpectedly.

## 6. Review, stage selected paths and commit

Only proceed after asset rights are resolved. The public images directory below includes the six photos: staging it is **not** approval of their licences.

Preview the explicit set:

```sh
git add --dry-run -- README.md .gitignore .env.example compose.yml .github/workflows/ci.yml backend frontend scripts docs/ARCHITECTURE.md docs/API.md docs/SECURITY.md docs/DEPLOYMENT.md docs/DEMO.md docs/PAYMENTS.md docs/VERIFICATION.md docs/ASSETS.md docs/AUDIT_FIXES.md docs/GITHUB-PUBLISHING.md docs/RESUME-PROJECT.md docs/learning/README.md docs/learning/Food-Fenzy-Interview-Quick-Guide.md
```

Inspect every proposed path. Broad source directories here still rely on the checked ignore rules; they are not permission to include unexpected files. Then stage the same reviewed set:

```sh
git add -- README.md .gitignore .env.example compose.yml .github/workflows/ci.yml backend frontend scripts docs/ARCHITECTURE.md docs/API.md docs/SECURITY.md docs/DEPLOYMENT.md docs/DEMO.md docs/PAYMENTS.md docs/VERIFICATION.md docs/ASSETS.md docs/AUDIT_FIXES.md docs/GITHUB-PUBLISHING.md docs/RESUME-PROJECT.md docs/learning/README.md docs/learning/Food-Fenzy-Interview-Quick-Guide.md
git diff --cached --stat
git diff --cached --name-only
git diff --cached --check
git diff --cached
```

Read the actual diff locally, including test fixtures and documentation. Inspect staged binary images separately. For an accidentally staged new file before the first commit, `git rm --cached -- path/to/file` removes it from the index while keeping the local file; avoid recursive commands on unreviewed directories. After a first commit, `git restore --staged -- path/to/file` unstages new changes.

Run the checks in README if you need fresh acceptance, using a disposable environment for database/browser tests. Do not assume the historical verification counts describe a new run. Then:

```sh
git commit -m "Add Food Fenzy marketplace application and documentation"
git status --short
```

Do not use `git add .` or force-add ignored files to bypass an exclusion.

## 7. Connect and push after your review

For the new empty repository and no existing origin:

```sh
git remote add origin git@github.com:YOUR_USERNAME/food-fenzy.git
git remote -v
git ls-remote --heads origin
```

For a truly empty remote, the last command should succeed without listing branches. If it lists commits/branches, stop and inspect them first. If origin already exists, verify its ownership/URL rather than adding or replacing it blindly.

Once the target and staged/committed content are correct:

```sh
git push -u origin main
```

This is the publication step. The preparation task has **not** executed it.

**If the remote already contains work:** fetch and inspect its history. For a beginner, clone it into a separate directory and copy only the reviewed project files into that clone, preserving its existing README/licence/history deliberately. Commit the combined changes there. Do not use force-push or blindly merge unrelated histories to silence an error; preserve both histories until the intended result is clear.

## 8. Verify GitHub and finish the portfolio entry

Open the repository and verify that the README, Mermaid diagram, source folders and documentation links render correctly. Confirm `.env`, `.tooling`, backups, private documents and local screenshots are absent from the file tree and commits. Inspect the first **Actions** run; backend/frontend/e2e jobs must actually pass before you claim CI success. Browser tests use synthetic data inside their CI stack. Do not upload raw local test logs to debug a failure without reviewing them.

Use the **About** settings to add the description and topics such as `react`, `typescript`, `spring-boot`, `java`, `postgresql`, `docker`, `food-ordering`, `razorpay` and `portfolio-project`. Topic names are public even for a private repository; use only generic technology/product terms. See [official topic instructions](https://docs.github.com/en/repositories/managing-your-repositorys-settings-and-features/customizing-your-repository/classifying-your-repository-with-topics).

Leave the website field empty until you have a working, reviewed public demo. A localhost address or temporary webhook tunnel is not a project demo. Once public and checked, add the GitHub URL to your résumé; use [RESUME-PROJECT.md](RESUME-PROJECT.md) for wording. A successful CI run does not eliminate the documented real-provider refund limitation.

## If a secret was committed elsewhere

Revoke/rotate it first. Adding `.gitignore` or deleting it in a later commit does not erase history, forks or other clones. Identify the affected repositories, plan coordinated history cleanup, and follow GitHub's [sensitive-data removal instructions](https://docs.github.com/en/authentication/keeping-your-account-and-data-secure/removing-sensitive-data-from-a-repository). Do not rewrite shared history or force-push without reviewing the consequences. No historical safety claim is made for this empty local `.git` directory or any uninspected remote.
