#!/usr/bin/env python3
"""Every path in the app reports itself, and no path can quietly stop reporting.

This is the inventory. One line per subsystem: the file that owns it and the call that proves the
subsystem is instrumented in the code - not in a list, in the code. The check fails when a file no
longer contains its call, so a refactor that drops a step, a file that is renamed, or a subsystem
that is added without one is a red build instead of a missing line on a phone.

The rule behind it (his, 2026-12-24): every failure names itself, and diagnostics are never removed
for any release - the media paths and the chat included, from the moment they work.

Run with --list to print the inventory.
"""
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent

# subsystem, file, the calls that must be in it, what it covers
INVENTORY = [
    ('startup', 'java/com/devicehealth/app/PhoneHealthApp.kt',
     ['Trace.install', 'Trace.flushPrevious', 'MainThreadWatch.start'],
     'the application process, the report, and the stall watch'),
    ('report file', 'java/com/devicehealth/app/Trace.java',
     ['trace.txt', 'flushPrevious', 'public static void mark', 'public static void fail', 'stalled'],
     'the rolling file, its upload on the next launch, marks, failures and stalls'),
    ('report screen', 'java/com/devicehealth/app/DiagReport.java',
     ['Trace.mark("diag.report")'],
     'the one report a person hands over: build, device, the run\'s trace, the error log, the last '
     'crash and logcat, in a single file the share sheet can send'),
    ('stall watch', 'java/com/devicehealth/app/MainThreadWatch.java',
     ['Trace.stalled', 'STALL_MS'],
     'a main thread that stops beating'),
    ('store init', 'java/com/devicehealth/app/StoreInit.kt',
     ['Trace.mark("store.init")'],
     'the database, the key store and the migrations, off the main thread'),
    ('pin', 'java/com/devicehealth/app/PinActivity.java',
     ['Trace.enter("pin.done")'],
     'the lock and what it opens'),
    ('registration', 'glue/org/thoughtcrime/securesms/bridge/BridgeOnboarding.kt',
     ['Trace.enter("registration")', 'Trace.enter("store.metadata")', 'Trace.enter("store.write")'],
     'the HTTP registration, the local metadata and the write into the store'),
    ('job manager', 'jobmanager-port/org/thoughtcrime/securesms/jobmanager/JobManager.java',
     ['Trace.enter("jobmanager.init")'],
     'the queue start that the network waits on'),
    ('bridge / network', 'glue/org/thoughtcrime/securesms/bridge/BridgeIdentity.kt',
     ['Trace.enter("bridge."'],
     'every HTTP answer from the bridge: identity, whoami, invite, errors'),
    ('chat open', 'glue/org/thoughtcrime/securesms/bridge/ChatEntry.kt',
     ['Trace.enter("chat.registerKeys")', 'Trace.enter("chat.seed")'],
     'the keys step and the account seed before the conversation screen'),
    ('notifications / fcm', 'glue/org/thoughtcrime/securesms/gcm/BridgeFcmService.kt',
     ['Trace.mark("fcm.received")'],
     'a push that starts a fetch'),
    ('media', 'java/com/devicehealth/app/attach/WorkerAttachmentTransport.kt',
     ['Trace.mark("media.upload")', 'Trace.mark("media.download")'],
     'upload and download, before either is switched on for people'),
    ('media open', 'bubble-port/org/thoughtcrime/securesms/video/exo/PartDataSource.java',
     ['Trace.mark("media.open")', 'Trace.fail("media.open"'],
     'an attachment file the player opened, and a row that had no local file to open'),
    ('media open / draft', 'bubble-port/org/thoughtcrime/securesms/video/exo/BlobDataSource.java',
     ['Trace.mark("media.open.blob")', 'Trace.fail("media.open"'],
     'a draft the recorder is still holding, opened for review before sending'),
    ('pairing / invite', 'java/com/devicehealth/app/NativeDashSections.java',
     ['Trace.mark("pairing.invite")'],
     'the code that pairs the second phone'),
    ('chat screen / send', 'java/com/devicehealth/app/ConversationHostActivity.kt',
     ['Trace.mark("chat.screen")'],
     'the conversation screen opening, which is where a send starts from'),
    ('recovery', 'glue/org/thoughtcrime/securesms/recovery/RecoveryHttpServer.kt',
     ['Trace.mark("recovery."'],
     'every recovery call the phone answers'),
    ('emoji data', 'emoji-port/org/signal/emoji/EmojiSource.kt',
     ['Trace.mark("emoji.latest")', 'Trace.enter("emoji.load")'],
     'the emoji data every screen waits on, which used to wait for ever'),
    ('emoji warm-up', 'java/com/devicehealth/app/StoreInit.kt',
     ['Trace.enter("emoji.warm")', 'Trace.fail("emoji.warm"', 'Trace.mark("blob.init")'],
     'the emoji data and the blob store loaded off the main thread before a screen can ask for them'),
    ('blob wait', 'core-util-port/org/signal/core/util/contentproviders/BlobProvider.java',
     ['Trace.mark("blob.wait")', 'Trace.mark("blob.wait.done")'],
     'a caller that reached the blob store before it was initialized, which waits for ever'),
    ('glide components', 'java/com/devicehealth/app/PhoneHealthApp.kt',
     ['Trace.fail("glide.components"'],
     'the image loader components, without which no ciphertext image draws'),
    ('emoji panel', 'bubble-port/org/thoughtcrime/securesms/mediakeyboard/SignalEmojiKeyboardRepository.kt',
     ['Trace.mark("emoji.pages")'],
     'the emoji keyboard asking for its pages, which is the panel opening'),
    ('sticker panel', 'bubble-port/org/thoughtcrime/securesms/mediakeyboard/SignalStickerKeyboardRepository.kt',
     ['Trace.mark("sticker.packs")'],
     'the sticker tab asking for the packs it lists'),
    ('sticker send', 'bubble-port/org/thoughtcrime/securesms/conversation/v2/ConversationFragment.kt',
     ['Trace.mark("sticker.send")'],
     'a sticker picked in the keyboard and sent, including one the store does not hold'),
    ('voice record', 'bubble-port/org/thoughtcrime/securesms/components/MicrophoneRecorderView.java',
     ['Trace.mark("voice.record.start")', 'Trace.mark("voice.record.saved")',
      'Trace.mark("voice.record.cancel")', 'Trace.mark("voice.record.locked")',
      'Trace.mark("voice.record.blocked")'],
     'the hold-to-record button: started, locked, saved, thrown away, and a press the microphone refused'),
    ('voice send', 'bubble-port/org/thoughtcrime/securesms/conversation/v2/ConversationFragment.kt',
     ['Trace.mark("voice.send")'],
     'a finished note handed to the send path'),
    ('voice play', 'bubble-port/org/thoughtcrime/securesms/components/voice/VoiceNoteMediaController.kt',
     ['Trace.mark("voice.play")'],
     'a note starting to play'),
    ('fonts', 'java/com/devicehealth/app/Fonts.java',
     ['Trace.fail', 'public static Typeface load'],
     'the fonts a screen asks for, which no longer stop it'),
    ('job service', 'jobmanager-port/org/thoughtcrime/securesms/jobmanager/JobSchedulerScheduler.java',
     ['Trace.mark("jobservice.start")', 'Trace.fail("jobservice.start"'],
     'the queue waking up, including the case where it is not built yet'),
    ('chat fragment', 'bubble-port/org/thoughtcrime/securesms/conversation/v2/ConversationFragment.kt',
     ['Trace.mark("chat.fragment.create")', 'Trace.mark("chat.fragment.view")', 'Trace.mark("chat.fragment.ready")'],
     'the conversation screen itself: created, drawn and ready'),
    ('chat header', 'conversation-port/org/thoughtcrime/securesms/conversation/ConversationTitleView.java',
     ['Trace.mark("chat.header.avatar")'],
     "a tap on the chat header's picture, which used to land on nothing"),
    ('fcm job service', 'bubble-port/org/thoughtcrime/securesms/gcm/FcmJobService.java',
     ['Trace.mark("fcmjob.start")', 'Trace.fail("fcmjob.start"'],
     'a push waking the app in the background'),
]

# paths that must report too, but whose entry point is not written yet: the check refuses them going
# quiet once the file exists, and stays out of the way while it does not
FUTURE = [
]


def main():
    listing = '--list' in sys.argv
    problems = []

    for subsystem, rel, tokens, covers in INVENTORY:
        path = HERE / rel
        if not path.exists():
            problems.append('%s: %s is gone. The inventory names it; move the entry with the code.'
                            % (subsystem, rel))
            continue
        text = path.read_text(encoding='utf-8')
        for token in tokens:
            if token not in text:
                problems.append('%s: %s no longer contains %s' % (subsystem, rel, token))
        if listing:
            print('%-22s %-72s %s' % (subsystem, rel, covers))

    for subsystem, rel, token in FUTURE:  # noqa: B007 - kept for the next subsystem
        path = HERE / rel
        if path.exists() and token not in path.read_text(encoding='utf-8'):
            problems.append('%s: %s exists and reports nothing; add a mark at its entry point'
                            % (subsystem, rel))

    if problems:
        for p in problems:
            print('check-diagnostics: FAIL - ' + p)
        print('\nREFUSING: a path that stops reporting is a failure nobody can name on a phone.')
        return 1

    if not listing:
        print('check-diagnostics: ok - %d path(s) report themselves' % len(INVENTORY))
    return 0


if __name__ == '__main__':
    sys.exit(main())
