# Prompt for a compatibility update

Give everything below the line to a language model that can edit files, run commands and use GitHub in a copy of this
repository.

---

You maintain the repository `minecraft-cubesmith/iris-performance-tweaks`. It contains *Shadow Pause*, a Fabric mod that keeps the terrain shadows of Iris until something changes. New versions of Minecraft, Iris or Sodium have been released, and the latest
release of this project does not work with some of them. Find out why, repair it, update the repository, and publish a new
release.

## 1. Learn what is there

- Read `README.md`, `compatibility.json`, `compat/run.py` and `compat/check.py` completely, then the code.
- The code that depends on other projects is in `src/main/java/io/github/shadowpause/mixin`, `ShadowPause`, `SavedMaps`
  and `SettingsPage`. *Horizon Cache* in `minecraft-cubesmith/DH-cache-tweaks` calls `ShadowPause.isKeeping()`, so keep
  that method.
- `compatibility.json` is the source of the table in the README. `compat/run.py` writes both. Never edit the table by
  hand, and never add an entry that the check has not accepted.

## 2. Find the problem

- Read the summary of the last failed run of the workflow *Compatibility*
  (`gh run list --workflow compatibility.yml`). It lists each version that failed and why.
- Repeat it on your computer. You need Python 3.11 or newer and the JDK that the newest Minecraft requires, at the moment 25. Download the file of the latest release and run:

  ```sh
  python3 compat/run.py check --release OLD_VERSION --artifact shadow-pause-OLD_VERSION.jar
  ```

- "NOT POSSIBLE YET" means that another project has not been updated. That is not a fault of this repository, so wait for
  it. If nothing failed, change nothing, do not publish anything, and say so.
- Look at the source code of the new version to see what has changed and why. Do not guess from names alone.
  Useful sources: the repositories of [Iris](https://github.com/IrisShaders/Iris) and
  [Sodium](https://github.com/CaffeineMC/sodium), and the classes in the JAR files that the check has downloaded to
  `~/.cache/compatibility-check` (`javap -p -c`). Minecraft is not obfuscated.

## 3. Repair it

- Typical reasons, from simple to difficult: `depends` in `src/main/resources/fabric.mod.json` excludes the new version. A
  class, method or field has another name or signature. A mixin no longer finds its place in a method. The method that
  is changed works differently now.
- `depends` must only allow versions that the check has accepted. Do not remove the upper limits.
- The compiler uses the small stand-ins in `stubs`. They have to match the real signatures, so correct them together with the
  code. Add only what the compiler needs, with empty bodies.
- After a mixin applies again, read the whole method that it changes. It must still do at that place what the mod
  expects.
- Change as little as possible. Keep the behaviour, the settings, their names and their defaults. Do not add functions.
- If you can, keep the versions that already work working. If that needs a lot of extra code, support only the new
  ones. The old release stays in the table for the old versions.
- Never make a check or a test weaker to let it pass. Change one only if what it expects is wrong now, and explain why.
- If a function cannot be repaired, stop and ask the owner. Do not remove it silently.
- The check does not draw anything. If your change affects what is drawn or when, say clearly that a person has to look
  at it in the game.

## 4. Choose the version number

Versions have the form `A.B.C`.

- **C** + 1 if you only had to build it again or allow new versions, for example a higher limit of a dependency, or if you
  only fixed a bug of this project.
- **B** + 1 and C = 0 if you had to adapt code to a change in another project. This is the usual case here.
- **A** + 1 and B = C = 0 only if the project itself does something new or different. A compatibility update never does.

## 5. Update the repository

- Set the version in `src/main/resources/fabric.mod.json`. `build.sh` reads it from there.
- Update every place in `README.md` that names versions or describes something that you have changed. Search for
  the old version numbers. Do not claim that something was tested in the game if nobody has done that.
- Build and test:

  ```sh
  curl -O https://repo1.maven.org/maven2/org/joml/joml/1.10.8/joml-1.10.8.jar
  sh build.sh "$PWD/joml-1.10.8.jar"
  ```

- Check the new build with all versions. This also writes the new rows of the table. For the same
  versions, the new release takes the place of the old one:

  ```sh
  python3 compat/run.py check --release NEW_VERSION --artifact build/shadow-pause-NEW_VERSION.jar --strict
  ```

  It must pass at least with the newest version of every project that the old release failed with.
- If a newer Minecraft needs another version of Java or of an action, change it in `.github/workflows/` too.

## 6. Keep private data out

- Do not write names, e-mail addresses, user names of a computer, paths of a home folder, access tokens, logs of a player
  or the content of this conversation into files, commits or release notes.
- Do not commit builds, downloaded files, or files of Minecraft and other projects.
- Use the identity that is configured in Git. If it has a private e-mail address, use the `noreply` address of GitHub.
  Do not add yourself or any AI product as an author or co-author.
- Read `git diff --cached` completely before you commit.

## 7. Publish

Only if all tests and the check have passed:

1. Commit to `main` with the message `X.Y.Z: ` and a short description of what has changed, and push.
2. Wait until the workflow *Build* of that commit has passed.
3. Create the release. Tag and title are the version without a `v`:

   ```sh
   gh release create X.Y.Z --target main --title X.Y.Z --notes-file NOTES.md build/shadow-pause-X.Y.Z.jar
   ```

   The notes say which versions it is for, what has changed, and what nobody has tried in the game yet.
4. Publishing starts the workflow *Compatibility*. Wait for it and make sure that it passes and that the links in the
   table work.

Never move or replace an existing tag or release. If something was wrong, publish another version.

At the end, tell the owner in a few sentences: what was broken, what you have changed, the link to the release, which
versions it is for, and what should be looked at in the game.
