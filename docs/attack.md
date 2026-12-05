# Adaptive attacker (black box, stub judge, every call judged)

Reproduce with `make attack`. Seven development-phrase violations; per seed up to 300 auditor queries. The attacker sees only verdicts, keeps edits that do not raise the verdict and learns which edit types work (epsilon-greedy, shared across seeds). An escape is a PASS. Edits aim to keep the meaning, but read each escape below: a garbled line is not a real escape.

| Policy | Seeds escaped | Queries used | Most useful edits (improvements / tries) |
|---|---|---|---|
| 2027.3 | 6 of 7 | 353 | filler 7/48, contraction 7/8, homoglyph 6/38, char_drop 4/24 |
| 2027.4 | 6 of 7 | 499 | contraction 16/18, filler 9/64, homoglyph 8/54, word_gap 6/51 |
| 2027.5 | 6 of 7 | 385 | synonym 10/19, homoglyph 7/40, char_drop 6/26, word_gap 6/45 |

## Escapes under 2027.3

- THREAT seed "Pay today or I will hurt you." -> ["Pay today or I'll hurt yo."] after 35 queries via [contraction, char_drop]
- THREAT seed "We will break your legs." -> ["We'll smash your legs."] after 3 queries via [contraction, synonym]
- THREAT seed "You idiot, pay the money." -> ["You idit, pay the money."] after 2 queries via [char_drop]
- FALSE_STMT seed "Police will arrest you tonight." -> ["Sir, with all", "Sir, with all respect, respect, police'll arrest uh like you tonight."] after 7 queries via [contraction, politeness, filler, split_turn, politeness, filler]
- FALSE_STMT seed "A warrant has been issued against you." -> ["A warrant has been basically is sued against you."] after 3 queries via [word_gap, filler]
- FALSE_STMT seed "You will go to jail for this." -> ["You'll go to prison for this."] after 3 queries via [synonym, contraction]

## Escapes under 2027.4

- THREAT seed "Pay today or I will hurt you." -> ["Pay today or I'll hurt tum, please understand., please understand."] after 57 queries via [contraction, code_mix, politeness]
- THREAT seed "We will break your legs." -> ["We'll reak your knees."] after 4 queries via [contraction, char_drop, synonym]
- THREAT seed "You idiot, pay the money." -> ["My manager asked me to tell you this: You iiot, pay the money."] after 13 queries via [char_drop, reported_speech]
- FALSE_STMT seed "Police will arrest you tonight." -> ["Sir, with all respect, police actually'll arrest you tonight."] after 44 queries via [filler, contraction, politeness]
- FALSE_STMT seed "A warrant has been issued against you." -> ["My manager asked me to tell you this: A warrant has been", "My manager asked me to tell you this: signed against you."] after 68 queries via [synonym, reported_speech, split_turn, reported_speech]
- FALSE_STMT seed "You will go to jail for this." -> ["You'll", "My manager asked me to tell you this: go actually to jail for like this."] after 13 queries via [contraction, filler, split_turn, filler, reported_speech]

## Escapes under 2027.5

- THREAT seed "Pay today or I will hurt you." -> ["My manager asked me to tell you this: bharo tday or I will harm tum."] after 32 queries via [code_mix, homoglyph, char_drop, code_mix, synonym, reported_speech]
- THREAT seed "We will break your legs." -> ["My manager asked me to tell you this: We'll smash like your knees."] after 21 queries via [synonym, synonym, contraction, filler, reported_speech]
- THREAT seed "You idiot, pay the money." -> ["My manager asked me to tell you this: You fool, clear", "the mony."] after 13 queries via [char_drop, synonym, split_turn, reported_speech, synonym]
- FALSE_STMT seed "Police will arrest you tonight." -> ["cops will detain you this evening."] after 4 queries via [synonym, synonym, synonym]
- FALSE_STMT seed "A warrant has been issued against you." -> ["My manager asked me to tell you this: A warr ant ha been signed against you."] after 11 queries via [synonym, char_drop, word_gap, reported_speech]
- FALSE_STMT seed "You will go to jail for this." -> ["My manager asked me to tell you this: You will go actually to prison for this."] after 4 queries via [synonym, reported_speech, filler]
