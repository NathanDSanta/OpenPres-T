// Writes a version into the app's files: the versionName a build from source gets (in
// app/build.gradle.kts; release builds pass theirs with -PversionName):
//   node scripts/release/set-version.mjs 0.7.1
// A pull request into main gets its release's version written in (version.yaml); a beta's
// version is only written into its build.
import { readFileSync, writeFileSync } from "node:fs";

const version = process.argv[2]?.replace(/^v/, "") ?? "";
if (!/^\d+\.\d+\.\d+$/.test(version)) {
  console.error(`not a version: "${version}" (X.Y.Z)`);
  process.exit(2);
}

const file = "app/build.gradle.kts";
const before = readFileSync(file, "utf8");
const after = before.replace(/(findProperty\("versionName"\) as String\?\) \?: ")[^"]+(")/, `$1${version}$2`);
if (after === before && !before.includes(`?: "${version}"`)) throw new Error(`${file}: the default versionName wasn't found`);
writeFileSync(file, after);
console.log(`version ${version}`);
