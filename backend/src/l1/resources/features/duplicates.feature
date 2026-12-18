Feature: Duplicate suggestions

  Background:
    Given the table "incubator.suggestions" contains:
      | id | lemma     | gloss                |
      | 1  | jaunvārds | Pirmais skaidrojums. |
      | 2  | jaunvards | Otrais skaidrojums.  |
    And the table "review.reviews" contains:
      | id                                   | public_id | reviewed_term | status | type    |
      | 00000000-0000-0000-0000-000000000001 | review001   | jaunvārds     | NEW    | UNKNOWN |
    And the table "review.review_suggestions" contains:
      | source_suggestion_id | review_id                              |
      | 1                    | 00000000-0000-0000-0000-000000000001 |

  Scenario Outline: Merging duplicates keeps one review with all suggestions
    Given the table "review.reviews" contains:
      | id              | public_id | reviewed_term | status | type    |
      | <otherReviewId> | review002 | jaunvards     | NEW    | UNKNOWN |
    And the table "review.review_suggestions" contains:
      | source_suggestion_id | review_id       |
      | <otherSuggestionId> | <otherReviewId> |
    When I POST "/api/reviews/<reviewId>/merge" with:
      """
      ["<otherReviewId>"]
      """
    Then the response status is 200
    And the response contains:
      """
      {"id": "<reviewId>", "sources": [{"id": <suggestionId>}, {"id": <otherSuggestionId>}]}
      """
    And GET "/api/reviews/by-public-id/review002" returns 404

    Examples:
      | reviewId                               | otherReviewId                          | suggestionId | otherSuggestionId |
      | 00000000-0000-0000-0000-000000000001 | 00000000-0000-0000-0000-000000000002 | 1            | 2                 |

  Scenario Outline: A wrongly merged suggestion can be separated into a new review
    Given the table "review.review_suggestions" contains:
      | source_suggestion_id | review_id  |
      | <otherSuggestionId> | <reviewId> |
    When I DELETE "/api/reviews/<reviewId>/suggestions/<otherSuggestionId>"
    Then the response status is 200
    And the response contains:
      """
      {"sources": [{"id": <suggestionId>}]}
      """
    And GET "/api/reviews?query=<lemma>" returns 200
    And the response contains:
      """
      {"items": [{"reviewedTerm": "<lemma>", "status": "NEW", "sourceCount": 1}]}
      """

    And GET "/api/reviews/<reviewId>/history" returns 200
    And the response contains:
      """
      {"items": [{"suggestionChange": {"action": "DETACHED", "submittedTerm": "<lemma>"}}]}
      """

    Examples:
      | reviewId                             | suggestionId | otherSuggestionId | lemma     |
      | 00000000-0000-0000-0000-000000000001 | 1            | 2                 | jaunvards |
