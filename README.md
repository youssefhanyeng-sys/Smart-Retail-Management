# Smart-Retail-Management

## How to push and pull

### One-time setup

Set your name and email, then clone the repo. Use the same email as your GitHub account.

```bash
git config --global user.name "Your Name"
git config --global user.email "you@example.com"
git clone https://github.com/youssefhanyeng-sys/Smart-Retail-Management.git
cd Smart-Retail-Management
```

### Every time you work

Run these from the project folder. Replace the commit message with a short description of your change.

```bash
git pull
git add .
git commit -m "Describe your change"
git pull --no-rebase
git push
```

If `git push` is rejected because someone pushed first, run `git pull --no-rebase`. If Git reports a conflict, open the files it names, agree on the right changes with the teammate, remove the conflict markers, then run `git add .`, `git commit -m "Resolve merge conflict"`, and `git push`.

### Team rules

- Pull before you start working.
- Commit small changes often, with a clear message.
- Never commit build output, such as `.class` files or generated build folders.
- Tell the team before editing a shared file.
