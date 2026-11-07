# Security policy

## Reporting a vulnerability

Please report security problems privately, not in a public issue.

Use GitHub's private vulnerability reporting: open the repository's **Security** tab and choose **Report a vulnerability**. Only the maintainer can see the report.

Please include:

- what the problem is and what an attacker could do with it,
- steps to reproduce it,
- the SwOp version, phone model, Android version and Shizuku version.

## What to expect

SwOp is a hobby project maintained by one person in their spare time, with no support and no warranty. There is no guaranteed response time. Reports may not be read or acted on for a long time, and some may never be fixed.

If a report is confirmed, the aim is to fix it and then publish an advisory that credits you, unless you would rather not be named. Please give a reasonable amount of time for a fix before disclosing the problem publicly.

## Scope

SwOp runs privileged calls through Shizuku, so problems such as another app being able to trigger SwOp's network changes, or SwOp exposing Shizuku access to other apps, are in scope.

Problems in Shizuku, Android, One UI or a mobile network are out of scope here. Please report those to the relevant project or vendor.

## Supported versions

Only the latest release is supported.
