Feature: Checking Tēzaurs

  Background:
    Given the table "dict.entries" contains:
      | id  | type_id | homonym_no | heading |
      | 100 | 1       | 1          | lemt    |
    And the table "dict.senses" contains:
      | id  | entry_id | parent_sense_id | gloss                 | order_no |
      | 300 | 100      |                 | Pieņemt lēmumu.       | 1        |
      | 301 | 100      | 300             | Pieņemt lēmumu tiesā. | 1        |
    And the table "incubator.suggestions" contains:
      | id | lemma     | gloss            |
      | 1  | lemt      | Izšķirt likteni. |
      | 2  | jaunvārds | Jauns vārds.     |

  Scenario Outline: A new sense is drafted next to the existing senses of the entry
    Given the table "review.reviews" contains:
      | id         | public_id | reviewed_term | status      | type  | matched_entry_id | meaning_already_exists | stage          | assignee  |
      | <reviewId> | review001 | lemt          | IN_PROGRESS | SENSE | <legacyEntryId>  | false                  | CHECKING_USAGE | redaktors |
    And the table "review.review_suggestions" contains:
      | source_suggestion_id | review_id  |
      | 1                    | <reviewId> |
    When I POST "/api/reviews/<reviewId>/usage/decision" with:
      """
      {"decision": "USED"}
      """
    Then the response status is 200
    And GET "/api/reviews/<reviewId>/senses" returns 200
    And the response contains:
      """
      [
        {"gloss": "<parentGloss>", "existingSenseId": <existingParentSenseId>, "parentSenseId": null},
        {"gloss": "<childGloss>", "existingSenseId": <existingChildSenseId>},
        {"gloss": "<newGloss>", "existingSenseId": null, "approved": false, "origin": "SUGGESTED"}
      ]
      """
    And Tēzaurs sense <existingChildSenseId> is a subsense of Tēzaurs sense <existingParentSenseId> in the draft

    Examples:
      | reviewId                             | legacyEntryId | existingParentSenseId | existingChildSenseId | parentGloss     | childGloss            | newGloss         |
      | 00000000-0000-0000-0000-000000000001 | 100           | 300                   | 301                  | Pieņemt lēmumu. | Pieņemt lēmumu tiesā. | Izšķirt likteni. |

  Scenario Outline: Selecting an existing Tēzaurs entry leaves its meaning to be checked
    Given the table "review.reviews" contains:
      | id         | public_id | reviewed_term | status      | type    | assignee  | stage            |
      | <reviewId> | review001 | lemt          | IN_PROGRESS | UNKNOWN | redaktors | CHECKING_TEZAURS |
    And the table "review.review_suggestions" contains:
      | source_suggestion_id | review_id  |
      | 1                    | <reviewId> |
    When I POST "/api/reviews/<reviewId>/type" with:
      """
      {"type": "SENSE", "matchedEntryId": <legacyEntryId>}
      """
    Then the response status is 200
    And the response contains:
      """
      {"stage": "CHECKING_TEZAURS", "type": "SENSE", "matchedEntryId": <legacyEntryId>, "meaningAlreadyExists": null}
      """

    Examples:
      | reviewId                             | legacyEntryId |
      | 00000000-0000-0000-0000-000000000001 | 100           |

  Scenario Outline: A sense that Tēzaurs already has is marked as existing
    Given the table "review.reviews" contains:
      | id         | public_id | reviewed_term | status      | type  | matched_entry_id | stage            | assignee  |
      | <reviewId> | review001 | lemt          | IN_PROGRESS | SENSE | <legacyEntryId>  | CHECKING_TEZAURS | redaktors |
    And the table "review.review_suggestions" contains:
      | source_suggestion_id | review_id  |
      | 1                    | <reviewId> |
    When I POST "/api/reviews/<reviewId>/tezaurs-meaning" with:
      """
      {"matchedEntryId": <legacyEntryId>, "meaningAlreadyExists": true}
      """
    Then the response status is 200
    And the response contains:
      """
      {"status": "ALREADY_EXISTS", "type": "SENSE", "matchedEntryId": <legacyEntryId>, "assignee": null}
      """

    Examples:
      | reviewId                             | legacyEntryId |
      | 00000000-0000-0000-0000-000000000001 | 100           |

  Scenario Outline: Confirming that a new word is used starts an entry draft with the next homonym number
    Given the table "review.reviews" contains:
      | id         | public_id | reviewed_term | status      | type  | stage          | assignee  |
      | <reviewId> | review001 | <term>        | IN_PROGRESS | ENTRY | CHECKING_USAGE | redaktors |
    And the table "review.review_suggestions" contains:
      | source_suggestion_id | review_id  |
      | <suggestionId>       | <reviewId> |
    When I POST "/api/reviews/<reviewId>/usage/decision" with:
      """
      {"decision": "USED"}
      """
    Then the response status is 200
    And GET "/api/reviews/<reviewId>/entry" returns 200
    And the response contains:
      """
      {"humanKey": "<draft>", "lexemes": [{"lemma": "<term>", "primary": true}]}
      """

    Examples:
      | reviewId                             | suggestionId | term      | draft       |
      | 00000000-0000-0000-0000-000000000002 | 2            | jaunvārds | jaunvārds:1 |
      | 00000000-0000-0000-0000-000000000001 | 1            | lemt      | lemt:2      |

  Scenario Outline: A word whose usage cannot be confirmed waits for more data
    Given the table "review.reviews" contains:
      | id         | public_id | reviewed_term | status      | type  | stage          | assignee  |
      | <reviewId> | review002 | jaunvārds     | IN_PROGRESS | ENTRY | CHECKING_USAGE | redaktors |
    And the table "review.review_suggestions" contains:
      | source_suggestion_id | review_id  |
      | 2                    | <reviewId> |
    When I POST "/api/reviews/<reviewId>/usage/decision" with:
      """
      {"decision": "NOT_CONFIRMED"}
      """
    Then the response status is 200
    And the response contains:
      """
      {"status": "INSUFFICIENT_DATA", "usageDecision": "NOT_CONFIRMED"}
      """
    And GET "/api/reviews/<reviewId>/entry" returns 204

    Examples:
      | reviewId                             |
      | 00000000-0000-0000-0000-000000000002 |
