# Testing report: Subham AI 3.0

## Important
No APK has been built or installed. This workspace has no Android SDK.
Nothing below was tested on Android.

## Passed
- 9 logic tests: data upgrade from version 1, conflicts, study blocks and breaks, approval before changes,
  moving overdue tasks, revision and exam plan, reminder list, memory controls, 3 AI request formats.
- Backup encryption: round trip and wrong-password rejection (plain Java).
- Screens in a desktop browser with a stand-in for the phone: dashboard, chat, plan, study, memory,
  automations, device, settings. No script errors. AI and weather replies were simulated.
- Java import check. Full Java compile was NOT possible.

## Not tested (check these after installing)
| Area | Try this |
|---|---|
| Build and install | GitHub Actions goes green; APK installs; old data still there |
| Real AI | Ask a question in English, then in Hindi |
| Voice | Tap orb and speak; interrupt a reply; change speed and voice |
| Notifications | Add a task 3 minutes ahead and close the app |
| Restart | Add a reminder, reboot, wait for it |
| Automations | Turn on a rule 3 minutes ahead; tap its notification |
| Permissions | Deny, then allow, microphone, calendar, location |
| Notification access | Grant it and check More > Device |
| Security | Turn on app lock; back up, then restore |
| Weather and animation | Set location; check smoothness and battery use |
| Claude and OpenAI-compatible | Only if you have keys |

## Known limits
- Wake phrase works only while the app is open.
- Voice choice and Hindi recognition depend on the phone. Voice gender is not labelled by Android.
- Reminders can be a few minutes late unless "Alarms & reminders" is allowed.
- Night review drafts tomorrow's plan when you tap the notification, not by itself.
- Scenes are drawn animations, not photo-realistic.
- File attachments are plain text only.
