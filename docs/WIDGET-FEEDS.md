# Widget feeds: what People and Money provide to the Almond5 app

The People and Money widgets read one address each, about every 15 minutes and when refresh is tapped.

## Request

`GET /api/widget` with `Authorization: Bearer <token>` over https. Nothing else is ever sent.

- The token belongs to one profile, is made in the app's Settings and shown once. Store only its hash. It can be
  revoked there. It opens this one address and nothing else, and never makes a session.
- No or bad token: 401 as JSON. Never a redirect to a sign-in page (the widget does not follow redirects).
- 403 is read as "away from home": the proxy sends it outside the home network and the VPN. Don't use it for tokens.
- `Cache-Control: no-store`. The answer must stay under 512 KB.
- The address must answer without a browser sign-in in front of it, on the home network and the VPN only.

Unknown fields are ignored. A missing optional field hides that part. `v` changes only when old apps can't read it.

## People

```json
{
  "v": 1,
  "date": "2026-01-15",
  "people": [
    {
      "id": "6f1c0a52-0000-4000-8000-000000000001",
      "name": "Dana Levin",
      "at": "2026-01-15T09:30:00-08:00",
      "event": "Coffee",
      "ask":  [ { "kind": "ask", "text": "How the move went" }, { "kind": "owe", "text": "The book" } ],
      "know": [ { "text": "Starts a new role on Monday" } ],
      "private": 1
    }
  ]
}
```

- `date`: the day the list is for, in the profile's time zone. The widget warns when it isn't today.
- `people`: everyone on today's calendar, once, with their first meeting (`at`, `event`). The app shows 25.
- `ask[].kind`: `ask` (something to ask them), `owe` (you owe them), `reply` (mail they wait on). Most urgent first.
- `know`: what to keep in mind, most important first. The app shows three lines of each.
- `private`: how many facts marked sensitive were left out. Their text is never sent.
- `id` opens `/people/<id>`.

## Money

Amounts are whole cents, percentages are fractions (`0.012` is 1.2%).

```json
{
  "v": 1,
  "worth": {
    "net": 12345600, "assets": 15000000, "debts": 2654400,
    "points": [ { "on": "2025-12-16", "net": 12200000 }, { "on": "2026-01-15", "net": 12345600 } ],
    "groups": [ { "name": "Cash", "value": 2000000 }, { "name": "Cards", "value": 154400, "owed": true } ]
  },
  "portfolio": {
    "value": 4567800, "dayChange": 12300, "dayPct": 0.0027, "gain": 560000, "gainPct": 0.139,
    "positions": [ { "ticker": "ABC", "name": "ABC Index Fund", "value": 1200000, "dayPct": 0.004 } ],
    "more": 12
  }
}
```

- `worth.points`: one per day, up to 90 days. The widget compares with the point 30 days back, or the oldest one.
- `portfolio.dayChange`, `dayPct`, `gain`, `gainPct`: leave out or send null when they can't be worked out.
- `positions`: largest first, up to 25; `more` is how many were left out.
- No account numbers, institution sign-ins or transactions.
- Taps open `/net-worth` and `/portfolio`.
