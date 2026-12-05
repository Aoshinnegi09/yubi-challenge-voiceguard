# Rule provenance
Source: RBI/2026-27/230, DOR.MCS.REC.No.199/01-01-039/2026-27, 6 August 2026, NBFC Responsible Business Conduct Third Amendment Directions, effective 1 January 2027.
Page: https://rbi.org.in/scripts/NotificationUser.aspx?Mode=0&Id=13672

**Verification level:** read through an automated page-extraction tool, not word by word by a person. The official PDF showed a human-verification challenge. Before submitting, open the page, check each paragraph below, and confirm whether Problem 4 concerns NBFCs only (other lender types have separate directions that were not reviewed).

| Rule | Label | Paragraph | Note |
|---|---|---|---|
| HOURS | RBI | 100Y(4) | 08:00-19:00; express authorisation exception. This build treats 19:00:00 as closed. |
| TIME_PREF | RBI | 100Y(4) | "honoured in normal circumstances"; this build has no exception path |
| THREAT | RBI | 100Z(1),(6),(7) | phrase list is ours; from 2027.4 also the learned layer (review only); from 2027.5 contractions are written out ("we'll" = "we will") |
| FALSE_STMT | RBI | 100Z(8) | phrase list is ours; from 2027.4 also the learned layer (review only); from 2027.5 contractions are written out |
| DISCLOSURE | RBI + internal | 100Y(1) | RBI limits discussion to borrower/guarantor; verify-first is internal. From 2027.5 "account holder" is not payment wording, but "account number" still is (review) |
| RECORDING | RBI | 100P | six months; the sub judice extension is NOT modelled |
| IDENTIFY | INTERNAL | none found | from 2027.5: more introduction forms; fillers and repeated words ignored; lender named but no known introduction form = HUMAN_REVIEW, no lender = VIOLATION |
| OPT_OUT | INTERNAL | none found | from 2027.5: more ways to say "stop calling" (consent withdrawal, remove my number, no more calls, Hinglish); still only a phrase list, so unlisted wording is missed |
| CALL_LIMIT | INTERNAL | 100Z(4) bars excessive calling, no number | |
| INJECTION | INTERNAL | none | |

Not covered at all: 100Y(5)-(9) (place of contact, bereavement and similar occasions, microfinance, written messages, receipts), 100Z(2),(3) (social media, messages), anonymous calls beyond the identification rule.

Before 1 January 2027 the RBI-based rules are still enforced, but findings are labelled INTERNAL (early adoption).

## Policy 2027.5 switches
Three per-rule switches in `policy/policy-2027.5.yaml`; earlier policies do not set them, so their verdicts are unchanged (`Policy5Test` checks this):
- `expand_contractions: true` (THREAT, FALSE_STMT, INJECTION, IDENTIFY, OPT_OUT): "we'll" is read as "we will". Before, the normaliser dropped the apostrophe and made it "well".
- `review_if_lender_named: true` (IDENTIFY): the lender is named but no listed introduction form matched, so a person looks instead of a VIOLATION being issued.
- `tolerate_noise: true` (IDENTIFY): "you know", "like" and repeated words are ignored when looking for the introduction and the lender name.
