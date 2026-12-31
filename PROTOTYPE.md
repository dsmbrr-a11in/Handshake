# Handshake Android prototype
Experimental AI-assisted vibe-coded project; creator is not a professional programmer. No warranty expressed or implied. Not professionally tested. Final open-source license pending.

Manual folder selection, six provider website shortcuts and explicit Android file sharing. Version 0.3 adds receiving one or multiple files through Android Share, content files through Open with, and shared text saved as a note. Received files are staged privately until the user chooses a project folder and taps Save copies to this project. A new filename is chosen when an original already exists. No API keys, server, automatic AI access, paid API integration or Compare Answers.

Pending copies survive an app restart. Saving runs off the UI thread. A failed copy is retained for retry and Handshake attempts to remove only its new incomplete destination. Receiving is limited to 50 pending files, 100 MiB per file and 250 MiB total. Handshake does not download text links or read file:// paths. The chosen Android document provider can synchronize a cloud folder using its own account.

The application ID remains org.handshake.prototype. The separate older Import Test APK has ID org.handshake.prototype.receivetest and is not this app. Debug APK signing keys can differ from older installations: if Android reports a signature conflict, stop and report it before removing an installed app. A production signing and distribution setup remains outstanding.

## Phone check
1. Install the new debug APK; open Handshake.
2. Choose your existing Handshake Test folder and allow access again, including saving.
3. In Claude, share the edited image file, choose Handshake, confirm the project folder, then tap Save copies to this project.
4. Check that the returned file appears in the folder. Repeat using the same filename and check that both versions remain.
5. Share the saved copy onward from Handshake. If Claude provides only a text link, download the actual file in Claude or your browser first, then share that file.

## Validation
The GitHub Actions build runs Android lint, JUnit/Robolectric tests and APK assembly. The tests cover Android intent registration, single/multiple/ClipData shares, text, source preservation, duplicate names, failed-write cleanup and retry, disk queue recovery and legacy project-folder selection. They do not establish compatibility with Claude's current share UI or installation on the user's phone; those require the phone check above.

Implementation references: https://developer.android.com/training/sharing/receive and https://developer.android.com/training/data-storage/shared/documents-files
