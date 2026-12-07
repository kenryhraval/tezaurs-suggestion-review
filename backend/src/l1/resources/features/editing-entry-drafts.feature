Feature: Editing entry drafts

  Background:
    Given the table "dict.entries" contains:
      | id  | type_id | homonym_no | heading |
      | 100 | 1       | 1          | lemt    |
    And the table "dict.lexeme_roles" contains:
      | id | name   |
      | 1  | Pamata |
    And the table "incubator.suggestions" contains:
      | id | lemma     | gloss        |
      | 1  | jaunvārds | Jauns vārds. |
    And the table "review.reviews" contains:
      | id                                   | public_id   | reviewed_term | status      | type  | usage_decision | stage    | assignee   |
      | 00000000-0000-0000-0000-000000000001 | review001   | jaunvārds     | IN_PROGRESS | ENTRY | USED           | DRAFTING | redaktors  |
    And the table "review.review_suggestions" contains:
      | source_suggestion_id | review_id                            |
      | 1                    | 00000000-0000-0000-0000-000000000001 |
    And the table "review.entries" contains:
      | id                                   | review_id                            | heading   | homonym_no | type |
      | 00000000-0000-0000-0000-000000000101 | 00000000-0000-0000-0000-000000000001 | jaunvārds | 1          | WORD |
    And the table "review.lexemes" contains:
      | id                                   | entry_id                             | lemma     | primary_lexeme | role_id | order_no |
      | 00000000-0000-0000-0000-000000000201 | 00000000-0000-0000-0000-000000000101 | jaunvārds | true           | 1       | 1        |

  Scenario Outline: Entry edits are saved
    When I PUT "/api/reviews/<reviewId>/entry" with:
      """
      {"heading": "<lemma>", "type": "WORD", "notes": "<notes>", "flags": {}}
      """
    Then the response status is 200
    And GET "/api/reviews/<reviewId>/entry" returns 200
    And the response contains:
      """
      {"notes": "<notes>"}
      """

    Examples:
      | reviewId                             | lemma     | notes              |
      | 00000000-0000-0000-0000-000000000001 | jaunvārds | Precizēts šķirklis |

  Scenario Outline: Lexeme edits are saved
    When I PUT "/api/reviews/<reviewId>/entry/lexemes/<lexemeId>" with:
      """
      {"lemma": "<lemma>", "primary": true, "roleId": <roleId>, "pronunciations": [], "flags": {}}
      """
    Then the response status is 200
    And GET "/api/reviews/<reviewId>/entry" returns 200
    And the response contains:
      """
      {"lexemes": [{"id": "<lexemeId>", "lemma": "<lemma>", "primary": true}]}
      """

    Examples:
      | reviewId                             | lexemeId                             | roleId | lemma       |
      | 00000000-0000-0000-0000-000000000001 | 00000000-0000-0000-0000-000000000201 | 1      | jaunvārdiņš |

  Scenario: Changing the entry selection discards the previous work
    Given the table "review.senses" contains:
      | id                                   | review_id                            | gloss                 | approved | order_no | origin    |
      | 00000000-0000-0000-0000-000000000301 | 00000000-0000-0000-0000-000000000001 | Jaunā šķirkļa nozīme. | true     | 1        | MANUAL    |
    And the table "review.examples" contains:
      | id                                   | review_id                            | sense_id                             | approved | source   | search_query | citation              | url                |
      | 00000000-0000-0000-0000-000000000401 | 00000000-0000-0000-0000-000000000001 | 00000000-0000-0000-0000-000000000301 | true     | EXTERNAL | jaunvārds    | Te lietots jaunvārds. | https://example.lv |
    When I POST "/api/reviews/00000000-0000-0000-0000-000000000001/type" with:
      """
      {"type": "SENSE", "matchedEntryId": 100}
      """
    Then the response status is 200
    And the response contains:
      """
      {"type": "SENSE", "matchedEntryId": 100, "stage": "CHECKING_TEZAURS", "meaningAlreadyExists": null, "usageDecision": null, "sources": [{"id": 1}]}
      """
    And GET "/api/reviews/00000000-0000-0000-0000-000000000001/entry" returns 204
    And GET "/api/reviews/00000000-0000-0000-0000-000000000001/senses" returns 200
    And the response contains:
      """
      []
      """
    And GET "/api/reviews/00000000-0000-0000-0000-000000000001/examples" returns 200
    And the response contains:
      """
      {"total": 0}
      """
