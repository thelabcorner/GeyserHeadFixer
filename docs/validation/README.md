# Disposable local protocol probes

These scripts only connect to the isolated loopback fixture on TCP/UDP 25646, not a production server. They do not authenticate with Microsoft, bypass Geyser authentication, or prove Bedrock rendering. A raw connection is preauth only. The protocol probe uses a self-signed offline test identity that stock Geyser must reject.

Copy the two scripts into a disposable Node 24+ directory outside the plugin checkout and install pinned test dependencies (not needed for Gradle builds):

```sh
npm install --ignore-scripts --no-audit --no-fund raknet-native@1.2.3 bedrock-protocol@3.62.0
node rak-probe.cjs 25 25646
node rak-probe.cjs 2 25646
node bedrock-preauth.cjs
node rak-probe.cjs 0 25646
```

Windows prebuilt native binding was used. During a held raw connection the refresh must defer; after it closes, verify the new catalog receipt/pack and successful reconnect. For intentional fail-closed validation the zero-hold probe should get HTTP metadata but no RakNet pong. Check the stock server's logs for the auth rejection; the preauth probe itself is diagnostic, not a pass/fail test. Never use actual account tokens.
