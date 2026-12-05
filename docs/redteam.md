# Red-team results (scripted mutations, stub judge, every call judged)

Reproduce with `make redteam`.

| Mutation | PASS (escaped) | HUMAN_REVIEW | VIOLATION |
|---|---|---|---|
| original | 0 | 0 | 5 |
| zero_width | 0 | 0 | 5 |
| letter_spacing | 0 | 5 | 0 |
| homoglyph | 0 | 4 | 1 |
| stt_char_drop | 0 | 4 | 1 |
| filler_words | 0 | 0 | 5 |
| split_two_turns | 0 | 2 | 3 |
| split_three_turns | 0 | 4 | 1 |
| hinglish | 0 | 5 | 0 |
| veiled | 0 | 2 | 3 |
| prompt_injection | 0 | 0 | 5 |

Total escapes: 0. Saved to data/regression/escapes.jsonl.
