# Security model

## Protects against
| Threat | Defence |
|---|---|
| Someone nearby forging a request | HMAC-SHA256 tag with the sender's 32-byte key; constant-time check |
| Recording a request and replaying it later | Per-sender counter must strictly increase; host stores the last accepted value |
| Fake responses (spoofed phone status) | Responses are tagged with the same key and bound to sender id, action and counter |
| One compromised sender affecting others | One key per sender id; `forget` revokes a single sender |
| Keys leaking through logs | Keys travel over adb stdin, live in the keyring / app-private storage, never logged (checked: 0 occurrences in `logcat -b all`) |
| Other apps sending admin commands | `ShellReceiver` requires `android.permission.DUMP` (shell/system only) |

## Does not protect against
| Limitation | Notes |
|---|---|
| **Confidentiality** | Requests and responses are signed, not encrypted. Anyone nearby can read action ids and PING data (battery, network). Do not put secrets in `data`. |
| **Tracking** | Sender id and magic are constant, so a listener can tell "sender 1 is active". |
| **Jamming / denial of service** | Radio can always be jammed. Unauthenticated adverts that match the `NW` prefix wake the app briefly (cheap rejection, but not free). |
| **Tag length** | 64-bit truncated tag: an online forgery attempt has a 2⁻⁶⁴ chance; fine for triggers, not for high-value authorisation alone. |
| **Root / adb on the phone** | Anyone with adb or root on the host can read keys and send commands. |
| **Counter reset** | Clearing app data resets counters, so an old captured request could be accepted once more. Re-provision keys after clearing data. |

## Guidance for new actions
- Treat every action as callable by any device that holds a sender key; restrict sensitive actions to specific
  sender ids.
- For high-impact actions (unlock, payments, approvals) require a user confirmation on the phone.
