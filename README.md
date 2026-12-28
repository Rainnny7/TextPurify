# TextPurify

👮🏼‍♂️ A fast, high quality RESTful API profanity filter and moderation tool.

## Endpoints

### POST `/content/process`
This endpoint is used to filter text content. The request body should be an encoded form with the following fields:

| Field         | Description                                                                | Required |
|---------------|----------------------------------------------------------------------------|----------|
| `content`     | The text content to be filtered.                                           | Yes      |
| `replaceChar` | The character to use for filtered content replacement.                     | No       |
| `ignoredTags` | The tags to ignore during filtering (see below).                           | No       |
| `context[...]` | Optional caller metadata as key/value pairs (e.g. `context[player]=Steve`). Omitted entirely when not sent. | No      |

#### Content tags
| Tag             | Description                                       |
|-----------------|---------------------------------------------------|
| `SEXUAL`        | Explicit sexual content                           |
| `VULGAR`        | Compound vulgar terms                             |
| `HATE_SPEECH`   | Slurs, hate groups, and discriminatory language   |
| `SELF_HARM`     | Self-harm encouragement                           |
| `SHOCK`         | Shock/gore meme references                        |
| `ADVERTISEMENT` | URLs and IP addresses                             |

#### Example

```bash
curl -X POST "https://purify.rainnny.club/content/process" \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "content=Check out http://spam.com for deals" \
  -d "context[player]=Steve" \
  -d "context[server]=Survival" \
  -d "context[cause]=Global Chat"
```

Response:

```json
{
  "containsProfanity": true,
  "content": "Check out http://spam.com for deals",
  "replacement": "Check out *************** for deals",
  "matched": ["http://spam.com"],
  "tags": ["ADVERTISEMENT"],
  "score": 0.5,
  "context": {
    "player": "Steve",
    "server": "Survival",
    "cause": "Global Chat"
  }
}
```

| Field               | Description                                                                  |
|---------------------|------------------------------------------------------------------------------|
| `containsProfanity` | Whether any filtered content was detected.                                   |
| `content`           | The original input text.                                                     |
| `replacement`       | The filtered text, with matches replaced by `replaceChar` (default: `*`). It always has the same length as `content`. |
| `matched`           | The substrings that were filtered, in order and exactly as they were written. |
| `tags`              | The content tags that matched.                                               |
| `score`             | A value from 0–1 representing how severe the content is (see below).         |
| `context`           | Caller metadata echoed from the request. Omitted when not provided.          |

The score starts at the severity of the worst tag, and every further match adds 0.05. Discord alerts are sent from 0.6.

| Tag                        | Score |
|----------------------------|-------|
| `HATE_SPEECH`, `SELF_HARM` | 0.9   |
| `SEXUAL`                   | 0.7   |
| `SHOCK`                    | 0.6   |
| `VULGAR`, `ADVERTISEMENT`  | 0.5   |

Content can be up to 150,000 characters long. Anything longer is refused with `400 Bad Request`.

#### What is matched

Accents, styled letters, lookalikes from other alphabets, invisible characters, digits and symbols used as letters, stretched letters, and punctuation or spaces between single letters are all seen through. Terms are matched as whole words, except for the ones in [`strict-terms.txt`](API/src/main/resources/filter/strict-terms.txt), which are also found inside longer words. Words that should never be matched go in [`safe-words.txt`](API/src/main/resources/filter/safe-words.txt).

Context is fully optional. Clients that do not send `context[...]` fields behave exactly as before — filtering is unchanged and the response omits the `context` key.

## Admin API

Admin routes let you manage the profanity filter list without editing MongoDB directly. All `/admin/**` endpoints require the `X-Admin-Api-Key` header.

### Configuration

Set the admin API key in `application.yml`:

```yaml
admin:
  api-key: "your-secret-key" # Leave empty to disable admin routes
```

If the key is empty, admin routes return `503 Service Unavailable`. If the key is missing or incorrect, they return `401 Unauthorized`.

### Authentication

Include the admin API key on every admin request:

```bash
-H "X-Admin-Api-Key: your-secret-key"
```

### Admin Endpoints

| Method   | Route                      | Description                     -                      |
|----------|----------------------------|--------------------------------------------------------|
| `GET`    | `/admin/list`              | Get the full profanity list                            |
| `PUT`    | `/admin/list`              | Replace the entire profanity list                      |
| `POST`   | `/admin/list/reload`       | Reload the list from MongoDB into memory               |
| `POST`   | `/admin/list/reseed`       | Replace all words and phrases with the default lists from GitHub, keeping whitelisted links |
| `GET`    | `/admin/words`             | Get words/phrases for a tag and language               |
| `POST`   | `/admin/words`             | Add one or more words or phrases                       |
| `DELETE` | `/admin/words`             | Remove a specific word or phrase                       |
| `GET`    | `/admin/whitelisted-links` | List whitelisted links                                 |
| `POST`   | `/admin/whitelisted-links` | Add a whitelisted link                                 |
| `DELETE` | `/admin/whitelisted-links` | Remove a whitelisted link                              |
| `GET`    | `/admin/stats`             | Get per-tag word and phrase counts                     |

#### Add a word

```bash
curl -X POST "http://localhost:7500/admin/words" \
  -H "X-Admin-Api-Key: your-secret-key" \
  -H "Content-Type: application/json" \
  -d '{"tag":"VULGAR","language":"ENGLISH","terms":["badword"]}'
```

Terms containing spaces are automatically stored as phrases unless `type` is set to `WORD` or `PHRASE`. A term needs at least 2 letters or digits.

#### Remove a word

```bash
curl -X DELETE "http://localhost:7500/admin/words" \
  -H "X-Admin-Api-Key: your-secret-key" \
  -H "Content-Type: application/json" \
  -d '{"tag":"VULGAR","language":"ENGLISH","term":"badword"}'
```

#### Get list stats

```bash
curl "http://localhost:7500/admin/stats" \
  -H "X-Admin-Api-Key: your-secret-key"
```

#### Get full list

```bash
curl "http://localhost:7500/admin/list" \
  -H "X-Admin-Api-Key: your-secret-key"
```
