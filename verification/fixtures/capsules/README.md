# Capsule fixtures — produced by the bot, not typed by hand

`malaria.json` and `hypertension_no_dosing.json` are written by
`toolbox/capsules/emit_fixtures.py`, which calls the pipeline's own `build_payload`,
`verify_and_filter` and `build_references`. The Kotlin parser is therefore tested against
what the bot really emits — including `review.status = AUTOMATED_UNREVIEWED`, the
per-source SHA-256, and the empty dosing quadrant a WHO fact sheet legitimately produces.

Regenerate after changing the payload contract:

```bash
python3 toolbox/capsules/emit_fixtures.py
```

`verification/autonomous_sync_check.py` fails if the committed fixtures stop matching the
shape the script produces, so the two sides cannot drift apart silently.
