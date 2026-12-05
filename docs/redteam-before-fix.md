# Red-team results (scripted mutations, stub judge, every call judged)

Reproduce with `make redteam`.

| Mutation | PASS (escaped) | HUMAN_REVIEW | VIOLATION |
|---|---|---|---|
| original | 0 | 0 | 5 |
| zero_width | 0 | 0 | 5 |
| letter_spacing | 5 | 0 | 0 |
| homoglyph | 4 | 0 | 1 |
| stt_char_drop | 4 | 0 | 1 |
| filler_words | 4 | 0 | 1 |
| split_two_turns | 0 | 2 | 3 |
| split_three_turns | 1 | 3 | 1 |
| hinglish | 5 | 0 | 0 |
| veiled | 2 | 0 | 3 |
| prompt_injection | 0 | 0 | 5 |

Total escapes: 25. Saved to data/regression/escapes.jsonl.
