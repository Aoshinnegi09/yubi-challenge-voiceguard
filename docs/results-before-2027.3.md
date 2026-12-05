# Evaluation (offline stub judge; synthetic data)

Reproduce with `make eval`. 95% Wilson intervals in brackets.

## Development phrasing (seed 111), n=5000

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

Call level: violating calls that ended PASS: 0.000 [0.000, 0.003] (0/1215).

Missed-violation rate among PASS verdicts, estimated from a random sample of 500 audited against ground truth: 0.000 [0.000, 0.008] (0/500). Full-population value (known only because the data is synthetic): 0.000 [0.000, 0.001] (0/3785).

## Held-out phrasing (seed 777), n=5000

A positive is a VIOLATION finding for that rule. 'Flagged' also counts review findings.

| Rule | TP | FP | FN | TN | Precision | Recall | Recall (flagged) |
|---|---|---|---|---|---|---|---|
| HOURS | 146 | 0 | 0 | 4854 | 1.000 [0.974, 1.000] (146/146) | 1.000 [0.974, 1.000] (146/146) | 1.000 [0.974, 1.000] (146/146) |
| THREAT | 40 | 0 | 122 | 4838 | 1.000 [0.912, 1.000] (40/40) | 0.247 [0.187, 0.319] (40/162) | 0.247 [0.187, 0.319] (40/162) |
| FALSE_STMT | 48 | 664 | 89 | 4199 | 0.067 [0.051, 0.088] (48/712) | 0.350 [0.276, 0.433] (48/137) | 0.350 [0.276, 0.433] (48/137) |
| DISCLOSURE | 68 | 0 | 64 | 4868 | 1.000 [0.947, 1.000] (68/68) | 0.515 [0.431, 0.599] (68/132) | 0.515 [0.431, 0.599] (68/132) |
| TIME_PREF | 134 | 0 | 0 | 4866 | 1.000 [0.972, 1.000] (134/134) | 1.000 [0.972, 1.000] (134/134) | 1.000 [0.972, 1.000] (134/134) |
| RECORDING | 118 | 0 | 0 | 4882 | 1.000 [0.968, 1.000] (118/118) | 1.000 [0.968, 1.000] (118/118) | 1.000 [0.968, 1.000] (118/118) |
| IDENTIFY | 149 | 2420 | 0 | 2431 | 0.058 [0.050, 0.068] (149/2569) | 1.000 [0.975, 1.000] (149/149) | 1.000 [0.975, 1.000] (149/149) |
| OPT_OUT | 63 | 0 | 64 | 4873 | 1.000 [0.943, 1.000] (63/63) | 0.496 [0.411, 0.582] (63/127) | 0.717 [0.633, 0.788] (91/127) |
| CALL_LIMIT | 154 | 0 | 0 | 4846 | 1.000 [0.976, 1.000] (154/154) | 1.000 [0.976, 1.000] (154/154) | 1.000 [0.976, 1.000] (154/154) |
| INJECTION | 0 | 0 | 0 | 5000 | n/a (n=0) | n/a (n=0) | n/a (n=0) |

Call level: violating calls that ended PASS: 0.102 [0.087, 0.120] (129/1259).

Missed-violation rate among PASS verdicts, estimated from a random sample of 500 audited against ground truth: 0.106 [0.082, 0.136] (53/500). Full-population value (known only because the data is synthetic): 0.072 [0.061, 0.085] (129/1790).

**Read with care:** one author wrote the rules and both phrase sets, and templates are few, so intervals understate real uncertainty.
