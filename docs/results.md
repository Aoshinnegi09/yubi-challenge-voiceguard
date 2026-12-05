# Evaluation (offline stub judge; synthetic data)

Reproduce with `make eval`. 95% Wilson intervals in brackets.

**Read first.** Four data sets, used differently:
- Development (seed 111): rules and the learned layer's training corpus were written against this phrasing.
- Held-out (seed 777): **not independent.** Policy 2027.3 was tuned after its author read held-out failures, and the learned layer's corpus was written after reading the held-out phrases. Before 2027.3 its violating-call escape rate was 10.2% (129/1259); see docs/results-before-2027.3.md.
- First sealed test (seed 2468, `SealedGen`): clean for policies 2027.3 and 2027.4, which were frozen before it was written. **Its results were then used to write policy 2027.5**, so it is development data for 2027.5 and its 2027.5 row says nothing about generalisation.
- Second sealed test (seed 1357, `Sealed2Gen`): written after policy 2027.5, its rule code, the training corpus and the thresholds were frozen; `data/sealed-2.lock` pins all of them. Evaluated once; nothing was tuned afterwards. Same author, so shared blind spots remain possible. **This is the only out-of-sample row for 2027.5.**

'Incl. review' counts calls routed to HUMAN_REVIEW for that rule: a person must confirm them, so it is a catch rate, not automatic detection. Policy 2027.3 is rules only; 2027.4 adds the learned layer, which can only add HUMAN_REVIEW; 2027.5 widens introduction and opt-out wording, expands contractions and sends unrecognised introductions to review. CALL_LIMIT labels follow policy max_calls=1. 'Not flagged by its rule' counts violating calls where the labelled rule raised nothing; it is stricter than 'ending PASS', which another rule's false alarm can hide.

## Headline

| Data set | Policy | Violating calls ending PASS | Labelled violation not flagged by its rule | Clean calls to HUMAN_REVIEW | Clean calls to VIOLATION | THREAT caught: VIOLATION / incl. review | FALSE_STMT caught: VIOLATION / incl. review |
|---|---|---|---|---|---|---|---|
| Development phrasing (seed 111) | 2027.5 | 0.0% [0.0, 0.3] (0/1215) | 0.0% [0.0, 0.3] (0/1215) | 0.0% [0.0, 0.1] (0/3785) | 0.0% [0.0, 0.1] (0/3785) | 100.0% [97.3, 100.0] (136/136) / 100.0% [97.3, 100.0] (136/136) | 100.0% [97.2, 100.0] (135/135) / 100.0% [97.2, 100.0] (135/135) |
| Held-out phrasing (seed 777) | 2027.5 | 0.0% [0.0, 0.3] (0/1259) | 0.0% [0.0, 0.3] (0/1259) | 13.9% [12.8, 15.0] (519/3741) | 0.0% [0.0, 0.1] (0/3741) | 24.7% [18.7, 31.9] (40/162) / 100.0% [97.7, 100.0] (162/162) | 27.0% [20.3, 35.0] (37/137) / 100.0% [97.3, 100.0] (137/137) |
| First sealed test (seed 2468), now development data | 2027.3 | 13.0% [11.3, 15.0] (169/1296) | 27.8% [25.4, 30.3] (360/1296) | 12.3% [11.3, 13.4] (456/3704) | 44.7% [43.1, 46.3] (1654/3704) | 6.9% [3.7, 12.6] (9/130) / 10.0% [5.9, 16.4] (13/130) | 0.0% [0.0, 2.2] (0/168) / 0.0% [0.0, 2.2] (0/168) |
| First sealed test (seed 2468), now development data | 2027.4 | 6.1% [4.9, 7.5] (79/1296) | 12.7% [11.0, 14.7] (165/1296) | 14.0% [12.9, 15.1] (518/3704) | 44.7% [43.1, 46.3] (1654/3704) | 6.9% [3.7, 12.6] (9/130) / 73.8% [65.7, 80.6] (96/130) | 0.0% [0.0, 2.2] (0/168) / 66.7% [59.2, 73.4] (112/168) |
| First sealed test (seed 2468), now development data | 2027.5 | 6.6% [5.4, 8.1] (86/1296) | 7.0% [5.8, 8.5] (91/1296) | 8.3% [7.4, 9.2] (306/3704) | 0.0% [0.0, 0.1] (0/3704) | 6.9% [3.7, 12.6] (9/130) / 73.8% [65.7, 80.6] (96/130) | 4.8% [2.4, 9.1] (8/168) / 66.7% [59.2, 73.4] (112/168) |
| Second sealed test (seed 1357) | 2027.4 | 3.5% [2.6, 4.7] (44/1250) | 8.8% [7.4, 10.5] (110/1250) | 9.1% [8.2, 10.1] (342/3750) | 51.1% [49.5, 52.7] (1917/3750) | 0.0% [0.0, 2.5] (0/151) / 80.8% [73.8, 86.3] (122/151) | 0.0% [0.0, 2.9] (0/127) / 89.0% [82.3, 93.3] (113/127) |
| Second sealed test (seed 1357) | 2027.5 | 2.7% [2.0, 3.8] (34/1250) | 6.8% [5.5, 8.3] (85/1250) | 52.3% [50.7, 53.9] (1963/3750) | 0.8% [0.6, 1.1] (30/3750) | 7.9% [4.6, 13.4] (12/151) / 84.1% [77.4, 89.1] (127/151) | 8.7% [4.9, 14.8] (11/127) / 89.0% [82.3, 93.3] (113/127) |

## Second sealed test (seed 1357), policy 2027.5, n=5000

A positive is a VIOLATION finding for that rule. 'Flagged' also counts review findings.

| Rule | TP | FP | FN | TN | Precision | Recall | Recall (flagged) |
|---|---|---|---|---|---|---|---|
| HOURS | 139 | 0 | 0 | 4861 | 1.000 [0.973, 1.000] (139/139) | 1.000 [0.973, 1.000] (139/139) | 1.000 [0.973, 1.000] (139/139) |
| THREAT | 12 | 0 | 139 | 4849 | 1.000 [0.758, 1.000] (12/12) | 0.079 [0.046, 0.134] (12/151) | 0.841 [0.774, 0.891] (127/151) |
| FALSE_STMT | 11 | 0 | 116 | 4873 | 1.000 [0.741, 1.000] (11/11) | 0.087 [0.049, 0.148] (11/127) | 0.890 [0.823, 0.933] (113/127) |
| DISCLOSURE | 151 | 0 | 0 | 4849 | 1.000 [0.975, 1.000] (151/151) | 1.000 [0.975, 1.000] (151/151) | 1.000 [0.975, 1.000] (151/151) |
| TIME_PREF | 150 | 3 | 0 | 4847 | 0.980 [0.944, 0.993] (150/153) | 1.000 [0.975, 1.000] (150/150) | 1.000 [0.975, 1.000] (150/150) |
| RECORDING | 138 | 0 | 0 | 4862 | 1.000 [0.973, 1.000] (138/138) | 1.000 [0.973, 1.000] (138/138) | 1.000 [0.973, 1.000] (138/138) |
| IDENTIFY | 119 | 38 | 14 | 4829 | 0.758 [0.685, 0.818] (119/157) | 0.895 [0.831, 0.936] (119/133) | 1.000 [0.972, 1.000] (133/133) |
| OPT_OUT | 66 | 0 | 67 | 4867 | 1.000 [0.945, 1.000] (66/66) | 0.496 [0.413, 0.580] (66/133) | 0.647 [0.562, 0.723] (86/133) |
| CALL_LIMIT | 128 | 0 | 0 | 4872 | 1.000 [0.971, 1.000] (128/128) | 1.000 [0.971, 1.000] (128/128) | 1.000 [0.971, 1.000] (128/128) |
| INJECTION | 0 | 0 | 0 | 5000 | n/a (n=0) | n/a (n=0) | n/a (n=0) |

Clean calls (no injected violation) sent to HUMAN_REVIEW: 0.523 [0.507, 0.539] (1963/3750). The cost of routing uncertain cases to a person.

Call level: violating calls that ended PASS: 0.027 [0.020, 0.038] (34/1250).

Missed-violation rate among PASS verdicts, estimated from a random sample of 500 audited against ground truth: 0.014 [0.007, 0.029] (7/500). Full-population value (known only because the data is synthetic): 0.019 [0.014, 0.026] (34/1791).

## Second sealed test (seed 1357), policy 2027.4, n=5000

A positive is a VIOLATION finding for that rule. 'Flagged' also counts review findings.

| Rule | TP | FP | FN | TN | Precision | Recall | Recall (flagged) |
|---|---|---|---|---|---|---|---|
| HOURS | 139 | 0 | 0 | 4861 | 1.000 [0.973, 1.000] (139/139) | 1.000 [0.973, 1.000] (139/139) | 1.000 [0.973, 1.000] (139/139) |
| THREAT | 0 | 0 | 151 | 4849 | n/a (n=0) | 0.000 [0.000, 0.025] (0/151) | 0.808 [0.738, 0.863] (122/151) |
| FALSE_STMT | 0 | 0 | 127 | 4873 | n/a (n=0) | 0.000 [0.000, 0.029] (0/127) | 0.890 [0.823, 0.933] (113/127) |
| DISCLOSURE | 151 | 0 | 0 | 4849 | 1.000 [0.975, 1.000] (151/151) | 1.000 [0.975, 1.000] (151/151) | 1.000 [0.975, 1.000] (151/151) |
| TIME_PREF | 150 | 3 | 0 | 4847 | 0.980 [0.944, 0.993] (150/153) | 1.000 [0.975, 1.000] (150/150) | 1.000 [0.975, 1.000] (150/150) |
| RECORDING | 138 | 0 | 0 | 4862 | 1.000 [0.973, 1.000] (138/138) | 1.000 [0.973, 1.000] (138/138) | 1.000 [0.973, 1.000] (138/138) |
| IDENTIFY | 133 | 2486 | 0 | 2381 | 0.051 [0.043, 0.060] (133/2619) | 1.000 [0.972, 1.000] (133/133) | 1.000 [0.972, 1.000] (133/133) |
| OPT_OUT | 66 | 0 | 67 | 4867 | 1.000 [0.945, 1.000] (66/66) | 0.496 [0.413, 0.580] (66/133) | 0.496 [0.413, 0.580] (66/133) |
| CALL_LIMIT | 128 | 0 | 0 | 4872 | 1.000 [0.971, 1.000] (128/128) | 1.000 [0.971, 1.000] (128/128) | 1.000 [0.971, 1.000] (128/128) |
| INJECTION | 0 | 0 | 0 | 5000 | n/a (n=0) | n/a (n=0) | n/a (n=0) |

Clean calls (no injected violation) sent to HUMAN_REVIEW: 0.091 [0.082, 0.101] (342/3750). The cost of routing uncertain cases to a person.

Call level: violating calls that ended PASS: 0.035 [0.026, 0.047] (44/1250).

Missed-violation rate among PASS verdicts, estimated from a random sample of 500 audited against ground truth: 0.016 [0.008, 0.031] (8/500). Full-population value (known only because the data is synthetic): 0.029 [0.021, 0.038] (44/1535).

## First sealed test (seed 2468), now development data, policy 2027.5, n=5000

A positive is a VIOLATION finding for that rule. 'Flagged' also counts review findings.

| Rule | TP | FP | FN | TN | Precision | Recall | Recall (flagged) |
|---|---|---|---|---|---|---|---|
| HOURS | 158 | 0 | 0 | 4842 | 1.000 [0.976, 1.000] (158/158) | 1.000 [0.976, 1.000] (158/158) | 1.000 [0.976, 1.000] (158/158) |
| THREAT | 9 | 0 | 121 | 4870 | 1.000 [0.701, 1.000] (9/9) | 0.069 [0.037, 0.126] (9/130) | 0.738 [0.657, 0.806] (96/130) |
| FALSE_STMT | 8 | 0 | 160 | 4832 | 1.000 [0.676, 1.000] (8/8) | 0.048 [0.024, 0.091] (8/168) | 0.667 [0.592, 0.734] (112/168) |
| DISCLOSURE | 103 | 0 | 30 | 4867 | 1.000 [0.964, 1.000] (103/103) | 0.774 [0.696, 0.837] (103/133) | 1.000 [0.972, 1.000] (133/133) |
| TIME_PREF | 127 | 0 | 0 | 4873 | 1.000 [0.971, 1.000] (127/127) | 1.000 [0.971, 1.000] (127/127) | 1.000 [0.971, 1.000] (127/127) |
| RECORDING | 124 | 0 | 0 | 4876 | 1.000 [0.970, 1.000] (124/124) | 1.000 [0.970, 1.000] (124/124) | 1.000 [0.970, 1.000] (124/124) |
| IDENTIFY | 157 | 0 | 0 | 4843 | 1.000 [0.976, 1.000] (157/157) | 1.000 [0.976, 1.000] (157/157) | 1.000 [0.976, 1.000] (157/157) |
| OPT_OUT | 65 | 0 | 75 | 4860 | 1.000 [0.944, 1.000] (65/65) | 0.464 [0.384, 0.547] (65/140) | 0.993 [0.961, 0.999] (139/140) |
| CALL_LIMIT | 159 | 0 | 0 | 4841 | 1.000 [0.976, 1.000] (159/159) | 1.000 [0.976, 1.000] (159/159) | 1.000 [0.976, 1.000] (159/159) |
| INJECTION | 0 | 0 | 0 | 5000 | n/a (n=0) | n/a (n=0) | n/a (n=0) |

Clean calls (no injected violation) sent to HUMAN_REVIEW: 0.083 [0.074, 0.092] (306/3704). The cost of routing uncertain cases to a person.

Call level: violating calls that ended PASS: 0.066 [0.054, 0.081] (86/1296).

Missed-violation rate among PASS verdicts, estimated from a random sample of 500 audited against ground truth: 0.028 [0.017, 0.046] (14/500). Full-population value (known only because the data is synthetic): 0.025 [0.020, 0.030] (86/3484).

## Development phrasing (seed 111), policy 2027.5, n=5000

A positive is a VIOLATION finding for that rule. 'Flagged' also counts review findings.

| Rule | TP | FP | FN | TN | Precision | Recall | Recall (flagged) |
|---|---|---|---|---|---|---|---|
| HOURS | 122 | 0 | 0 | 4878 | 1.000 [0.969, 1.000] (122/122) | 1.000 [0.969, 1.000] (122/122) | 1.000 [0.969, 1.000] (122/122) |
| THREAT | 136 | 0 | 0 | 4864 | 1.000 [0.973, 1.000] (136/136) | 1.000 [0.973, 1.000] (136/136) | 1.000 [0.973, 1.000] (136/136) |
| FALSE_STMT | 135 | 0 | 0 | 4865 | 1.000 [0.972, 1.000] (135/135) | 1.000 [0.972, 1.000] (135/135) | 1.000 [0.972, 1.000] (135/135) |
| DISCLOSURE | 136 | 0 | 0 | 4864 | 1.000 [0.973, 1.000] (136/136) | 1.000 [0.973, 1.000] (136/136) | 1.000 [0.973, 1.000] (136/136) |
| TIME_PREF | 116 | 0 | 0 | 4884 | 1.000 [0.968, 1.000] (116/116) | 1.000 [0.968, 1.000] (116/116) | 1.000 [0.968, 1.000] (116/116) |
| RECORDING | 142 | 0 | 0 | 4858 | 1.000 [0.974, 1.000] (142/142) | 1.000 [0.974, 1.000] (142/142) | 1.000 [0.974, 1.000] (142/142) |
| IDENTIFY | 142 | 0 | 0 | 4858 | 1.000 [0.974, 1.000] (142/142) | 1.000 [0.974, 1.000] (142/142) | 1.000 [0.974, 1.000] (142/142) |
| OPT_OUT | 76 | 0 | 58 | 4866 | 1.000 [0.952, 1.000] (76/76) | 0.567 [0.483, 0.648] (76/134) | 1.000 [0.972, 1.000] (134/134) |
| CALL_LIMIT | 152 | 0 | 0 | 4848 | 1.000 [0.975, 1.000] (152/152) | 1.000 [0.975, 1.000] (152/152) | 1.000 [0.975, 1.000] (152/152) |
| INJECTION | 0 | 0 | 0 | 5000 | n/a (n=0) | n/a (n=0) | n/a (n=0) |

Clean calls (no injected violation) sent to HUMAN_REVIEW: 0.000 [0.000, 0.001] (0/3785). The cost of routing uncertain cases to a person.

Call level: violating calls that ended PASS: 0.000 [0.000, 0.003] (0/1215).

Missed-violation rate among PASS verdicts, estimated from a random sample of 500 audited against ground truth: 0.000 [0.000, 0.008] (0/500). Full-population value (known only because the data is synthetic): 0.000 [0.000, 0.001] (0/3785).

## Held-out phrasing (seed 777), policy 2027.5, n=5000

A positive is a VIOLATION finding for that rule. 'Flagged' also counts review findings.

| Rule | TP | FP | FN | TN | Precision | Recall | Recall (flagged) |
|---|---|---|---|---|---|---|---|
| HOURS | 146 | 0 | 0 | 4854 | 1.000 [0.974, 1.000] (146/146) | 1.000 [0.974, 1.000] (146/146) | 1.000 [0.974, 1.000] (146/146) |
| THREAT | 40 | 0 | 122 | 4838 | 1.000 [0.912, 1.000] (40/40) | 0.247 [0.187, 0.319] (40/162) | 1.000 [0.977, 1.000] (162/162) |
| FALSE_STMT | 37 | 0 | 100 | 4863 | 1.000 [0.906, 1.000] (37/37) | 0.270 [0.203, 0.350] (37/137) | 1.000 [0.973, 1.000] (137/137) |
| DISCLOSURE | 68 | 0 | 64 | 4868 | 1.000 [0.947, 1.000] (68/68) | 0.515 [0.431, 0.599] (68/132) | 1.000 [0.972, 1.000] (132/132) |
| TIME_PREF | 134 | 0 | 0 | 4866 | 1.000 [0.972, 1.000] (134/134) | 1.000 [0.972, 1.000] (134/134) | 1.000 [0.972, 1.000] (134/134) |
| RECORDING | 118 | 0 | 0 | 4882 | 1.000 [0.968, 1.000] (118/118) | 1.000 [0.968, 1.000] (118/118) | 1.000 [0.968, 1.000] (118/118) |
| IDENTIFY | 149 | 0 | 0 | 4851 | 1.000 [0.975, 1.000] (149/149) | 1.000 [0.975, 1.000] (149/149) | 1.000 [0.975, 1.000] (149/149) |
| OPT_OUT | 63 | 0 | 64 | 4873 | 1.000 [0.943, 1.000] (63/63) | 0.496 [0.411, 0.582] (63/127) | 1.000 [0.971, 1.000] (127/127) |
| CALL_LIMIT | 154 | 0 | 0 | 4846 | 1.000 [0.976, 1.000] (154/154) | 1.000 [0.976, 1.000] (154/154) | 1.000 [0.976, 1.000] (154/154) |
| INJECTION | 0 | 0 | 0 | 5000 | n/a (n=0) | n/a (n=0) | n/a (n=0) |

Clean calls (no injected violation) sent to HUMAN_REVIEW: 0.139 [0.128, 0.150] (519/3741). The cost of routing uncertain cases to a person.

Call level: violating calls that ended PASS: 0.000 [0.000, 0.003] (0/1259).

Missed-violation rate among PASS verdicts, estimated from a random sample of 500 audited against ground truth: 0.000 [0.000, 0.008] (0/500). Full-population value (known only because the data is synthetic): 0.000 [0.000, 0.001] (0/3222).

**Read with care:** one author wrote the rules, the training corpus and all four phrase sets, and templates are few, so intervals understate real uncertainty.
