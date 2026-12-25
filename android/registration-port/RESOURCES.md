# Resources the registration port asks for

Every key below is read by a file in `android/registration-port/org/thoughtcrime/securesms/registration` through our own `R` (their `org.thoughtcrime.securesms.R` is edited to `com.devicehealth.app.R` in 11 files).

Their internal keys are kept as they are; the bodies are ours to write at the resource stage. Nothing in this port declares a resource - this file is the inventory the resource stage works from.
| type | referenced | already in our `android/res` | missing |
|---|---|---|---|
| drawable | 5 | 0 | 5 |
| layout | 3 | 0 | 3 |
| plurals | 1 | 0 | 1 |
| string | 28 | 0 | 28 |
| **total** | **37** | **0** | **37** |

Also read through another module's `R`, not counted above: `CoreUiR` 2 keys (`org.signal.core.ui`).

## drawable (5 missing)

```
ic_signal_backup
illustration_prepare_backup
image_other_device
image_transfer_phones
symbol_number_pad_24
```

## layout (3 missing)

```
fragment_registration_captcha
simple_spinner_dropdown_item
simple_spinner_item
```

## plurals (1 missing)

```
RegistrationActivity_debug_log_hint
```

## string (28 missing)

```
BackupProgressService_title
CountryCodeFragment__search_by
CountryCodeFragment__unknown_country
HelpFragment__debug_log
PrepareDevice_back_up_now
PrepareDevice_body
PrepareDevice_last_backup_description
PrepareDevice_skip_and_continue
PrepareDevice_title
RegistrationActivity_code_support_subject
RegistrationActivity_select_your_country
RegistrationActivity_support_bottom_sheet_body_call_to_action
RegistrationActivity_support_bottom_sheet_body_suggestions
RegistrationActivity_support_bottom_sheet_cta_contact_support_substring
RegistrationActivity_support_bottom_sheet_cta_troubleshooting_steps_substring
RegistrationActivity_support_bottom_sheet_title
RegistrationActivity_unable_to_connect_to_service
TransferAccount_body
TransferAccount_button
TransferAccount_continue_on_your_other_device
TransferAccount_continue_on_your_other_device_details
TransferAccount_learn_more
TransferAccount_messages_e2e
TransferAccount_the_device_you_are_transferring_to_is_out_of_date
TransferAccount_title
TransferAccount_unlock_to_transfer
ok
support_center_url
```

## String and plural bodies that name their app or advertise their product

| key | their body |
|---|---|
| `RegistrationActivity_code_support_subject` | Signal Registration - Verification Code for Android |
| `TransferAccount_the_device_you_are_transferring_to_is_out_of_date` | The device you\'re transferring to is out of date. Update Signal on that device and try again. |
