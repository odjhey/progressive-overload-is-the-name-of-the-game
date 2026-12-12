# Releasing an iOS app

## Before submitting a new app or an update

For a first submission, our practice is to prepare a short private walkthrough and notes that let the reviewer try the app. For an update, check both against the candidate build and demonstrate any new or changed feature the reviewer needs to see.

1. **Record one outcome on a physical iPhone.** Install from the archive selected for submission or its processed TestFlight build. Start with the Home Screen icon in view, tap it and follow a typical task through its visible result. For this app, repeat a lift, change its weight, save and pause on both entries in History. Use sample data where possible. Have the owner watch the finished file, including any personal information visible, and select the copy to share.
2. **Write six factual answers about this build.** Explain its purpose and audience, how to try its features (including any test access), and which services or tools they use. Cover regional differences, regulated services or licensed content, and purchases or subscriptions. Say when a category does not apply. Check the names, actions and results you describe against the selected movie.
3. **Save the private review material.** Upload the selected file under the version’s **App Review Information → Attachment**. App previews in **Previews and Screenshots** appear on the public product page. After the upload completes, enter the final **Notes**, save, reopen the version and check the saved text and attachment together.
4. **Confirm the review status.** For a new submission, check the version and build, choose **Add for Review → Submit for Review** when ready, and verify **Waiting for Review** in the submission detail. For an existing information request, follow Apple’s instructions, send the requested answers and footage in the private review thread, and confirm the reply appears. If App Store Connect also calls for resubmission, use **Update Review → Resubmit to App Review** and verify the queue status.

## What we learned from Offline Progressive Overload 1.0

For version 1.0, we chose a manual release and verified the free listing in the [Philippines](https://apps.apple.com/ph/app/offline-progressive-overload/id6844367052) and the [United States](https://apps.apple.com/us/app/offline-progressive-overload/id6844367052). Check price, storefront availability, local declarations and automatic expansion to new storefronts for each release.

### For the next update

1. Once the current version is **Ready for Distribution**, open the existing app in App Store Connect and add a version beside **iOS App**. Keep the bundle ID `com.odjhey.progressiveoverload` and its existing SKU. Set `MARKETING_VERSION` to the new store version and increment `CURRENT_PROJECT_VERSION` for the new upload. Save **What’s New in This Version** in the version page and review the listing details Apple carries forward. [Xcode project settings](../iosApp/iosApp.xcodeproj/project.pbxproj) · [Apple’s update steps](https://developer.apple.com/help/app-store-connect/update-your-app/create-a-new-version)
2. Test the upgrade with a populated log on a disposable installation. Record a lift in the previous version, export a backup, then install the candidate over it. Open it offline, find the original lift, repeat it at a new weight, and reopen the app. Check that both entries, their units and the training date survive. Restore the backup on a separate test installation. [Existing workout and backup tests](../README.md#verification)
3. Compare the changed features and dependencies with the saved screenshots, reviewer instructions, privacy answers and encryption declaration. Refresh whatever the update changes. For 1.0 three screenshots from one synthetic log showed how to find a lift, increase its weight, and see the session on the calendar. On our build Mac we ran one simulator at a time. When the iPhone still timed out on launch, a warm restart let us finish the captures. App Store Connect accepted a native iPhone set and a 13-inch iPad set and supplied the other iPhone sizes. [Submitted images and dimensions](../README.md#app-store-release-assets)

### For a new app

- **Set up the store identity early.** Register the target’s explicit bundle ID on the same developer team, then select it under **Apps → New App**. If it’s missing from the picker, check the registration and team. Choose a unique internal SKU and give App Store Connect access to the teammates who manage the app. Check the display name before preparing artwork. “Progressive Overload” was taken, and “Offline Progressive Overload” was available. The description field appears on the iOS version page after the record exists. [Create an app record](https://developer.apple.com/help/app-store-connect/create-an-app-record/add-a-new-app)
- **Prepare the public and reviewer information together.** Open the live privacy and support URLs from a clean browser and from Settings. Give the reviewer a short route through the main feature, working sign-in details if needed, and a reachable private contact. Choose price, territories and release timing explicitly. Check the account’s outstanding declarations before enabling a market. [This app’s support page](https://overload.odjhey.com/support/) · [Privacy policy](https://overload.odjhey.com/privacy/)
- **Inspect the archive before answering the privacy questions.** In 1.0, the app stored workout data locally, while its bundled rendering SDK called file APIs that required a reason. Xcode packaged separate app and SDK privacy manifests. We also published **Data Not Collected** in the App Privacy questionnaire. For another app, review its actual data flows, SDKs and encryption use before selecting answers. [Manifest locations and SDK rationale](../README.md#app-store-release-assets)

### From archive to review

In Xcode, select the app scheme and a generic iOS device, then choose **Product → Archive**. In Organizer, select that archive and choose **Distribute App → App Store Connect** to upload it. For this app, the scheme is **ProgressiveOverload**.

| What happened in 1.0 | What to do next time |
| --- | --- |
| The website was signed in, but Xcode reported `Failed to Use Accounts`. | Before archiving, open **Xcode → Settings → Apple Accounts** and verify the account can see the intended team. |
| Distribution export then stopped at `Copy failed`. The distribution log showed `rsync` rejecting `--extended-attributes` during IPA packaging. | Inspect the distribution log for the failing step. For this Homebrew conflict, the same archive exported successfully with `PATH=/usr/bin:/bin:/usr/sbin:/sbin` scoped to the `xcodebuild -exportArchive` command. |
| Xcode reported a successful upload while Apple was still processing the build. | Save the delivery receipt and signed archive. If the upload outcome is unclear, check App Store Connect for that version and build before retrying. Check the current SDK requirement before the next archive. [Apple’s submission requirements](https://developer.apple.com/support/upcoming-requirements/) |
| **Add for Review** created a draft. | After processing, attach the exact build to the version, save, choose **Add for Review**, then **Submit for Review**. Open the submission detail and verify the version, build and **Waiting for Review** status. [Apple’s submission statuses](https://developer.apple.com/help/app-store-connect/reference/app-information/app-and-submission-statuses) |

### Responding to a request for more information

For version 1.0, App Review asked for a walkthrough on a physical device running the latest OS and answers about the app. We put the recording and answers in both the private review reply and the version’s App Review Information. Check the review message for the specific evidence requested. Delivery warnings about future SDK deadlines are tracked separately.

- Verify the installed build came from the submitted archive. A development build can display the same version and build numbers.
- Include the launch from the Home Screen. Pause long enough to see what changed after each tap. Watch the recording at normal speed and match the written instructions to the actions shown.
- Check both fields after uploading an attachment. In our submission the upload refreshed the form and restored earlier notes. We pasted the revised notes again, saved and reopened the page before resubmitting.
- Keep reviewer correspondence, submission receipts and private recordings outside the public source tree.

### After approval

For a manual release, check for **Pending Developer Release**, then choose **Release This Version** when ready. After the status changes to **Ready for Distribution**, open the public listing in the target storefronts. Install the App Store build, record a session, reopen the log and export a backup.
