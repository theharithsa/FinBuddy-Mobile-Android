# FinBuddy Android skills

Use this catalog for the native Android app in this checkout. Start with [service-android](service-android/SKILL.md) for code paths, data boundaries and the handoff. Open the workflow skill that matches the work.

| When working on | Skill |
| --- | --- |
| Screens, navigation, accessibility or motion | [project-design](project-design/SKILL.md) |
| Compose features, fixes or data contracts | [project-implementation](project-implementation/SKILL.md) |
| JVM, device, Firebase and upgrade checks | [project-testing](project-testing/SKILL.md) |
| Dynatrace actions, opt-in and verification | [project-observability](project-observability/SKILL.md) |
| Signed bundles, closed testing and recovery | [project-deployment](project-deployment/SKILL.md) |
| User guides, privacy and review materials | [project-documentation](project-documentation/SKILL.md) |
| Resuming work or recording evidence | [project-handoff](project-handoff/SKILL.md) |

[catalog.json](catalog.json) records skill paths, service ownership, entry points and test commands. The native app is the service maintained here. The [FinBuddy web and Firebase repository](https://github.com/theharithsa/finbuddy) owns the shared API, Firebase policy and public Help Center.

These workflows adapt [App Launchpad 1.18.0](https://github.com/theharithsa/app-launchpad-template/blob/bad1c398767d43630b45617cdf18d984ed3606b1/.agents/skills/app-launchpad/SKILL.md) to the Android checkout. For server telemetry work, use [dt-obs 1.7.0](https://github.com/theharithsa/app-launchpad-template/blob/bad1c398767d43630b45617cdf18d984ed3606b1/.agents/skills/dt-obs/SKILL.md) alongside the backend's own instructions. Both references point to the reviewed upstream commit. The [catalog schema](https://github.com/theharithsa/app-launchpad-template/blob/bad1c398767d43630b45617cdf18d984ed3606b1/schemas/catalog.schema.json) defines the metadata format.

When a workflow changes, update its skill and the linked source, tests or handoff that establish the behavior. When adding a skill, match its folder and frontmatter name, register it in the catalog and verify its links and commands.
