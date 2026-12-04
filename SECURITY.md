# Security policy

## Reporting a vulnerability

Please report security problems privately through GitHub: open the repository's **Security** tab and choose **[Report a vulnerability](https://github.com/nishankk18/tuneline/security/advisories/new)**. Don't open a public issue.

Include what you found, how to reproduce it, and what an attacker could do with it. You'll get a reply within a week. Once a fix is out, you'll be credited in the advisory unless you'd rather not be.

## Supported versions

Only the latest code on `main` gets security fixes. There are no long-term support branches.

## What's in scope

- How the app stores provider logins (portal address and MAC, Xtream username and password, playlist links) and the TMDB key on the device.
- The `tuneline://` links the app accepts.
- Parsing of data from providers: M3U, XMLTV, Xtream and Stalker responses.
- Anything that sends your data somewhere you didn't choose.

## Out of scope

- The content or behavior of IPTV providers and their streams.
- Problems that need someone to already control your TV or have adb access to it.
