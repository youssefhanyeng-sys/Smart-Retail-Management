# Smart Retail Management System

Shared repository for the Smart Retail Management team. Use this guide to download the project, contribute code and keep your local copy up to date.

## 1. First-time setup

1. Install [Git](https://git-scm.com/downloads) and create a [GitHub account](https://github.com/signup).
2. Ask the repository owner to invite you as a collaborator and accept the invitation. Anyone can clone this public repository, but only authorized collaborators can push to it.
3. Open Git Bash, PowerShell or the VS Code terminal. Configure Git with your own details:

```bash
git config --global user.name "Your Name"
git config --global user.email "your-github-email@example.com"
```

Use an email verified on your GitHub account, or your GitHub-provided no-reply email for privacy.

4. Clone the repository (only once):

```bash
git clone https://github.com/youssefhanyeng-sys/Smart-Retail-Management.git
cd Smart-Retail-Management
```

If prompted to sign in when pushing, use Git Credential Manager's browser sign-in or an appropriate personal access token. GitHub account passwords cannot authenticate HTTPS Git pushes. Never share a token.

## 2. Before starting work — Pull

Open the project folder in your terminal. Save or commit any unfinished work before switching branches.

```bash
git switch main
git pull --ff-only origin main
git switch -c feature/your-task
```

Replace `feature/your-task` with your own unique branch name, such as `feature/login` or `fix/inventory`. If you already created your task branch, use `git switch feature/your-task` instead, then update it as described in section 5.

## 3. After editing — Commit and push

Test your work first. Run these commands from the project root:

```bash
git status
git add .
git diff --cached
git commit -m "Describe your changes"
git push -u origin feature/your-task
```

Review staged files before committing, and replace the example commit message and branch name. After the first successful push to that branch, simply use `git push` for subsequent commits.

## 4. Merge your code — Pull request

1. Open the [repository](https://github.com/youssefhanyeng-sys/Smart-Retail-Management).
2. Click **Compare & pull request**, or open **Pull requests > New pull request**.
3. Select `main` as the base branch and your feature branch as the compare branch.
4. Explain what you changed and create the pull request.
5. Ask a teammate to review it and merge after review and testing.
6. Update your local main branch after the merge:

```bash
git switch main
git pull --ff-only origin main
```

## 5. Update your feature branch

If teammates merged changes into main while you were working, commit your own changes first, then run the following while on your feature branch:

```bash
git fetch origin
git merge origin/main
git push
```

If your branch has not been pushed before, use `git push -u origin feature/your-task` instead.

## 6. Troubleshooting

### Merge conflicts

Run `git status` to find conflicting files. Open them in your editor, agree on the correct changes with your teammate, and remove the conflict markers (`<<<<<<<`, `=======`, `>>>>>>>`). Test the resolved code, then run:

```bash
git add .
git commit -m "Resolve merge conflicts"
git push
```

To cancel an unfinished merge, use `git merge --abort`.

### Push rejected (non-fast-forward)

If someone updated your remote feature branch, commit your local work first, then run `git pull --no-rebase` while on that feature branch. Resolve any conflicts and push again. Never force-push over a teammate's work.

If your local main branch has diverged, stop and ask the team before proceeding; do not reset or force-push it.

### Permission denied

Check that you accepted the invitation and authenticated with the correct GitHub account. Check the remote using `git remote -v`.

## 7. Git cheat sheet

| Command | Purpose |
| --- | --- |
| `git clone <url>` | Download the project for the first time |
| `git pull` | Retrieve and integrate remote changes |
| `git status` | Check current branch and changed files |
| `git switch -c <branch>` | Create and switch to a new branch |
| `git add .` | Stage changes in the current directory and its children |
| `git commit -m "message"` | Save staged changes locally |
| `git push` | Upload commits to GitHub |
| `git branch` | List local branches |

## 8. Team rules

- Pull the latest main before starting a task.
- Use your own feature branch and a pull request to merge into main.
- Communicate before editing files another teammate is working on.
- Commit small changes with meaningful messages and test before pushing.
- Never commit passwords, API keys, private data, or generated build output (including .class files).
- Never force-push to main or overwrite teammates' work.
- Track bugs and tasks in [GitHub Issues](https://github.com/youssefhanyeng-sys/Smart-Retail-Management/issues).

## Project setup

Installation and application run instructions will be added once the project source code and technology stack are uploaded.
