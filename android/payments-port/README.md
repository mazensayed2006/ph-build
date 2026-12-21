# Their payments package, ported: the model only

Copied from `signalapp/Signal-Android` at `c05596c` (8.40.2), their
`org.thoughtcrime.securesms.payments` package: **41 of its 112 files, 3,784 of its 10,355 lines**.
Nothing here is drawn, rewritten or approximated: every file is byte identical to their source
except the five declared lines in the table below.

**Why this is here at all.** Their payments screens and their entry points are gone from this app by
your decision, so the question was whether anything this branch ports still needs the package. It
does: `storage-port/StorageSyncHelper.kt` imports `org.thoughtcrime.securesms.payments.Entropy` and
syncs `SignalStore.payments` through it (`paymentsEntropy`, `mobileCoinPaymentsEnabled`,
`setEnabledAndEntropy`), and `recipients-port/Recipient.kt` reads
`SignalStore.inAppPayments.getDisplayBadgesOnProfile()`. The storage record for the account carries a
payments block, so a payments model is needed to build that record. What is **not** here is their
payments UI: no screen, no dialog, no view holder, no navigation.

## Where it sits

`android/payments-port/org/thoughtcrime/securesms/payments/`, their own package path, following the
rule in `android/MERGE-NOTES.md`: a ported package lands in its own `android/<layer>-port/`
directory and is **not** in `java.srcDirs` or `kotlin.srcDirs` until its dependency set compiles.
No file outside this directory is touched.

## What is here

| area | files | lines |
| --- | --- | --- |
| the model: `Payment`, `Payee`, `PaymentDecorator`, `PaymentParcelable`, `PaymentTransactionId`, `ReconstructedPayment`, `Balance`, `Entropy`, `Mnemonic`, `Direction`, `State`, `FailureReason`, `ServiceConfig` | 13 | 849 |
| their mobilecoin configuration and wallet: `Wallet`, `MobileCoinConfig`, `MobileCoinMainNetConfig`, `MobileCoinTestNetConfig`, `MobileCoinLedgerWrapper`, `MobileCoinLogAdapter`, `MobileCoinPublicAddress`, `MobileCoinPublicAddressProfileUtil`, `Payments` | 9 | 1280 |
| amounts, results and the export helper: `CryptoValueUtil`, `FiatMoneyUtil`, `CreatePaymentDetails`, `GeographicalRestrictions`, `PaymentSubmissionResult`, `TransactionSubmissionResult`, `PaymentTransactionLiveData`, `VerifierFactory`, `UnreadPaymentsRepository`, `DataExportUtil`, `PaymentsAddressException` | 11 | 629 |
| `currency/`: `CurrencyExchange`, `CurrencyExchangeRepository`, `CurrencyUtil`, `SupportedCurrencies` | 4 | 485 |
| `reconciliation/`: `LedgerReconcile`, `ZipList` | 2 | 316 |
| `history/TransactionReconstruction`, and `preferences/model/PayeeParcelable` (the one model class their UI subtree holds that the model references) | 2 | 225 |
| **total** | **41** | **3784** |

### Every file

| file | lines |
| --- | --- |
| `Balance.java` | 41 |
| `CreatePaymentDetails.java` | 67 |
| `CryptoValueUtil.java` | 36 |
| `DataExportUtil.java` | 90 |
| `Direction.java` | 33 |
| `Entropy.java` | 58 |
| `FailureReason.java` | 27 |
| `FiatMoneyUtil.java` | 135 |
| `GeographicalRestrictions.java` | 39 |
| `Mnemonic.java` | 43 |
| `MobileCoinConfig.java` | 62 |
| `MobileCoinLedgerWrapper.java` | 93 |
| `MobileCoinLogAdapter.java` | 47 |
| `MobileCoinMainNetConfig.java` | 106 |
| `MobileCoinPublicAddress.java` | 129 |
| `MobileCoinPublicAddressProfileUtil.java` | 57 |
| `MobileCoinTestNetConfig.java` | 94 |
| `Payee.java` | 65 |
| `Payment.java` | 92 |
| `PaymentDecorator.java` | 87 |
| `PaymentParcelable.java` | 214 |
| `PaymentSubmissionResult.java` | 56 |
| `PaymentTransactionId.java` | 42 |
| `PaymentTransactionLiveData.java` | 44 |
| `Payments.java` | 70 |
| `PaymentsAddressException.java` | 33 |
| `ReconstructedPayment.java` | 94 |
| `ServiceConfig.kt` | 20 |
| `State.java` | 33 |
| `TransactionSubmissionResult.java` | 51 |
| `UnreadPaymentsRepository.java` | 39 |
| `VerifierFactory.kt` | 39 |
| `Wallet.java` | 622 |
| `currency/CurrencyExchange.java` | 82 |
| `currency/CurrencyExchangeRepository.java` | 34 |
| `currency/CurrencyUtil.java` | 60 |
| `currency/SupportedCurrencies.java` | 309 |
| `history/TransactionReconstruction.java` | 115 |
| `preferences/model/PayeeParcelable.java` | 110 |
| `reconciliation/LedgerReconcile.java` | 263 |
| `reconciliation/ZipList.java` | 53 |

## What is not here

71 files, 6,571 lines, all of it UI:

| directory | files | lines |
| --- | --- | --- |
| `payments/` | 2 | 167 |
| `payments/backup/` | 4 | 297 |
| `payments/backup/confirm/` | 3 | 256 |
| `payments/backup/entry/` | 3 | 169 |
| `payments/backup/phrase/` | 5 | 349 |
| `payments/confirm/` | 5 | 1038 |
| `payments/create/` | 6 | 777 |
| `payments/deactivate/` | 2 | 119 |
| `payments/preferences/` | 18 | 1828 |
| `payments/preferences/addmoney/` | 4 | 165 |
| `payments/preferences/details/` | 3 | 432 |
| `payments/preferences/model/` | 6 | 380 |
| `payments/preferences/transfer/` | 3 | 238 |
| `payments/preferences/viewholder/` | 6 | 302 |
| `payments/securitysetup/` | 1 | 54 |
| **total** | **71** | **6571** |

`preferences/` is their payments home: the activity, pager, fragments, home adapter and view
holders, add money, transfer and QR scan, set currency, payment details and the item models.
`create/`, `confirm/`, `backup/`, `deactivate/` and `securitysetup/` are their send, recovery-phrase,
wallet-deactivation and security-setup screens. `MoneyView` is their amount widget and
`CanNotSendPaymentDialog` a dialog. None of it is model, and none of it is referenced from the files
here. `preferences/model/PayeeParcelable` is the single exception and it is here: it is a
`Parcelable` model class that `CreatePaymentDetails` and `PaymentParcelable` reference, and it holds
no UI.

## Declared edits

| file | line | theirs | here |
| --- | --- | --- | --- |
| `payments/FiatMoneyUtil.java` | 9 | `import org.thoughtcrime.securesms.R;` | `import com.devicehealth.app.R;` |
| `payments/MobileCoinMainNetConfig.java` | 10 | `import org.thoughtcrime.securesms.R;` | `import com.devicehealth.app.R;` |
| `payments/MobileCoinTestNetConfig.java` | 11 | `import org.thoughtcrime.securesms.R;` | `import com.devicehealth.app.R;` |
| `payments/MobileCoinMainNetConfig.java` | 71 | `R.raw.signal_mobilecoin_authority` | `R.raw.mobilecoin_authority` |
| `payments/MobileCoinTestNetConfig.java` | 60 | `R.raw.signal_mobilecoin_authority` | `R.raw.mobilecoin_authority` |

The three `R` imports are the app name. The two `R.raw` renames are the brand rule:
`signal_mobilecoin_authority` is their raw trust-root bundle, and the key carried their brand. The
key is `mobilecoin_authority` here, so the res stage must ship that raw asset under the new name.

| their key | here | what it is |
| --- | --- | --- |
| `signal_mobilecoin_authority` | `mobilecoin_authority` | their mobilecoin trust-root bundle, `res/raw` |

## What it resolves against today

338 imports. 180 are platform, 53 are third party libraries,
84 resolve to their code already in this tree (signal-service-port 24, editor-port 20, payments-port 14, database-port 6, dependencies-port 5, util-port 4, core-util-port 3, network-port 3, store-port-next 3, recipients-port 2), and
21 point at their code that is not here yet, 9 packages:

| package | classes | examples |
| --- | --- | --- |
| `org.thoughtcrime.securesms.payments.proto` | 7 | MobileCoinLedger, PaymentMetaData, PaymentMetaData |
| `com.devicehealth.app` | 3 | R, R, R |
| `org.signal.core.util` | 3 | Hex, Uint64RangeException, Uint64Util |
| `org.signal.libsignal.protocol` | 2 | IdentityKey, IdentityKeyPair |
| `org.signal.remoteconfig` | 2 | RemoteConfig, RemoteConfig |
| `org.thoughtcrime.securesms.database.model.databaseprotos` | 1 | CryptoValue |
| `org.thoughtcrime.securesms.keyvalue` | 1 | PaymentsValues |
| `org.thoughtcrime.securesms.net` | 1 | SignalNetwork |
| `org.whispersystems.signalservice.internal.push` | 1 | PaymentAddress |

`org.thoughtcrime.securesms.payments.proto` is their payments proto package, generated from their
`payments.proto`; it is not source in their tree either, so it arrives with the proto build, not with
a directory. `org.signal.remoteconfig.RemoteConfig` is theirs in `remoteconfig`, which this tree does
not carry yet.

## Resources it needs

Three references: one string (`CurrencyAmountFormatter_s_at_s`, the "amount at amount" format) and
the raw bundle above. `FiatMoneyUtil` also names `R.string` through the one import edited above.

## Deployer steps

1. Add `../payments-port` to `java.srcDirs` and `kotlin.srcDirs` when libmobilecoin, their payments
   protos and the key-value store are in place.
2. Carry the string and the raw bundle into `res`, the bundle under `mobilecoin_authority`.
3. Nothing to delete: no file in this tree duplicates any file here.

## It does not compile in this tree yet

It needs libmobilecoin (`com.mobilecoin.lib`), their payments protos, the key-value store, the
database's payment table, `SignalNetwork`, `RemoteConfig` and the recipients model, so it cannot
compile alone. That is why it sits outside the source sets, which is the rule this repo already
follows for every ported package.
