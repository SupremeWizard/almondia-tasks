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

### Home (optional, from app 1.6.1)

The checking account as Money's Home page shows it: the balance, how far it holds, and what is coming up. It is one more part of the same answer, beside `worth` and `portfolio`:

```json
"home": {
  "checking": { "name": "Checking", "balance": 841200, "at": "2026-01-15T07:10:00-08:00" },
  "horizon": 45,
  "minimum": 100000,
  "lowest": { "on": "2026-01-24", "amount": 251300 },
  "needsTransfer": false,
  "points": [ { "on": "2026-01-15", "low": 841200 }, { "on": "2026-01-16", "low": 780000 } ],
  "transfers": [ { "from": "Savings", "amount": 300000, "sendOn": "2026-01-20", "neededOn": "2026-01-23", "late": false } ],
  "onTheWay": [ { "from": "Savings", "amount": 150000, "expectedOn": "2026-01-16", "overdue": false } ],
  "coming": [ { "on": "2026-01-17", "label": "Electric", "amount": -8400, "balance": 771600, "kind": "bill", "estimate": true } ],
  "more": 12,
  "attention": 2,
  "checks": { "total": 42500, "count": 1, "out": [ { "payee": "Plumber", "amount": 42500, "writtenOn": "2026-01-10", "expectedOn": "2026-01-18", "number": "1042", "account": "First Bank checking", "stale": false } ] }
}
```

- Leave `home` out and the widget says that this Money has no Home view yet; send `"home": null` when there is no checking balance yet.
- `checking.balance` is needed; `at` is when the bank reported it.
- `horizon`: how many days ahead Money looks. `minimum`: the least checking should hold; balances under it are marked.
- `lowest`: the lowest point ahead, without the transfers still to make. `needsTransfer`: true when checking would go under the minimum without one. The widget then writes "Without a transfer, checking falls to ... on ...", otherwise "Covered for the next N days. The lowest point is ... on ...".
- `points`: the lowest balance of each day ahead, with the suggested transfers counted, up to 120 days.
- `transfers`: transfers still to make, up to 5. `onTheWay`: transfers already sent that have not arrived, up to 5.
- `coming`: payments and deposits ahead in the order they are counted, first 25; `amount` is negative for money out, `balance` is what checking holds after it, `kind` is `bill`, `item` or `transfer`. `more` is how many were left out.
- `attention`: how many things Money wants looked at. Only the number, the texts stay in Money.
- `checks` (optional, from app 1.6.4): checks written and not cashed yet. `total` and `count` cover all of them, `out` holds up to 10 with `payee`, `amount` (cents, written without a sign), `writtenOn`, `expectedOn` (the day it should clear, or null), `number` (digits only), `account` (optional, shown from app 1.13.0: the name of the account the check was written from, never its number) and `stale` (out for a long time). The widget lists them under "Checks". With `checks` in the answer it also shows the buttons "Add a check", which opens `/?check=new` in the browser, and from app 1.7.0 "Check photo", which opens `/?check=photo` (Money's form on its step for a picture of the check; the app never handles the picture). Leave `checks` out and the widget shows none of this. Who entered a check is not shown.
- Account names and the labels of payments are in this part, which the totals above don't have. No account numbers.
- Taps open `/`.

### Cards (optional, from app 1.6.2)

The credit cards as Money's Cards page shows them: what is owed, this month's spending, each card, and the latest charges.

```json
"cards": {
  "asOf": "2026-01-15",
  "owed": 431800, "pending": 31050, "pendingCount": 4,
  "month": 234000, "lastMonth": 210500,
  "cards": [ { "name": "Travel Card", "last4": "1234", "balance": 251800, "pending": 21050, "statement": 198000, "dueOn": "2026-01-24", "month": 140000 } ],
  "recent": [ { "on": "2026-01-15", "label": "Corner Bakery", "amount": -1250, "kind": "charge", "pending": true, "card": "1234" } ],
  "more": 31
}
```

- Leave `cards` out and the widget says that this Money has no Cards view yet; send `"cards": null` when there are no cards.
- `owed` is needed. `owed`, `pending`, `month`, `lastMonth` and a card's `balance`, `pending`, `statement` and `month` are positive sums.
- `month`: spent this month so far. `lastMonth`: spent last month up to the same day.
- `cards`: up to 12. `last4` is at most four digits, or left out; the widget drops anything longer, and never shows a card name or a `card` text with eight or more digits in it.
- `recent`: newest first, first 25 of the last 60 days; `amount` is negative for a charge and for a payment, positive for a refund; `kind` is `charge`, `refund` or `payment`; `card` is that card's last four digits, or its name. `more` is how many were left out.
- Never full card numbers. No people, and not who spent what.
- Taps open `/cards`.

## Keeping views from a person

From app 1.7.1 Money's answer may carry a top-level list `hidden` with the names of the parts it keeps from the person the token belongs to: any of `"home"`, `"worth"`, `"portfolio"`, `"cards"`.

```json
{ "v": 1, "worth": null, "portfolio": null, "home": { "checking": { "name": "Checking", "balance": 841200 } }, "hidden": ["worth", "portfolio"] }
```

- The widget shows no tab for a part named in `hidden`, drops that part even if the answer still carries it, and never opens on it. With one view left it shows no tab row.
- The list only tells the widget what to leave out. Keeping the numbers from that person is Money's job: it must not send them, since an older app version ignores the list and the answer is saved on the phone.
- Send the hidden parts as `null` or leave them out; both read the same. No list, an empty list, or anything that is not a list of names: all four views, as before. A name the app does not know is ignored.
- Whose token it is, and what that person may see, is decided by Money for each request. The app has no setting for it.

## Icons on the widgets

From app 1.7.0 each row starts with a small tile. The feeds carry no categories, so the widget picks the picture from whole words of the row's label ("Electric" gives a bolt, "Mortgage" a bank, "Grocer" a cart); a transfer, a check, money coming in and a credit card have their own. A label it has no picture for gets its first letter. Nothing in the feed needs to change for this.
