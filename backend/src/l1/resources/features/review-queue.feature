Feature: Review queue

  Scenario Outline: Imported suggestions enter the review queue
    Given the table "incubator.suggestions" contains:
      | id             | lemma   | gloss   | status         |
      | <suggestionId> | <lemma> | <gloss> | <legacyStatus> |
    When the scheduled import has run
    Then GET "/api/reviews?status=<reviewStatus>" returns 200
    And the response contains:
      """
      {"items": [{"reviewedTerm": "<lemma>", "status": "<reviewStatus>", "sourceCount": 1}]}
      """

    Examples:
      | suggestionId | lemma     | gloss        | legacyStatus | reviewStatus     |
      | 1            | jaunvārds | Jauns vārds. | 0            | NEW              |
      | 1            | jaunvārds | Jauns vārds. | 4            | READY_FOR_REVIEW |

  Scenario Outline: Editors find a review by a word from its suggested definition
    Given the table "incubator.suggestions" contains:
      | id                  | lemma        | gloss        |
      | <suggestionId>      | <lemma>      | <gloss>      |
      | <otherSuggestionId> | <otherLemma> | <otherGloss> |
    And the table "review.reviews" contains:
      | id            | public_id       | reviewed_term | status | type    |
      | <reviewId>      | <publicId>      | <lemma>       | NEW    | UNKNOWN |
      | <otherReviewId> | <otherPublicId> | <otherLemma>  | NEW    | UNKNOWN |
    And the table "review.review_suggestions" contains:
      | source_suggestion_id | review_id       |
      | <suggestionId>       | <reviewId>      |
      | <otherSuggestionId>  | <otherReviewId> |
    When I GET "/api/reviews?query=<query>"
    Then the response status is 200
    And the response contains:
      """
      {"items": [{"id": "<otherReviewId>"}], "totalItems": 1}
      """

    Examples:
      | reviewId                             | otherReviewId                        | suggestionId | otherSuggestionId | publicId  | otherPublicId | lemma | otherLemma | gloss          | otherGloss    | query  |
      | 00000000-0000-0000-0000-000000000001 | 00000000-0000-0000-0000-000000000002 | 1            | 2                 | review001 | review002     | alfa  | beta       | Pirmais burts. | Otrais burts. | otrais |

  Scenario Outline: Editors see only the reviews in the chosen status
    Given the table "incubator.suggestions" contains:
      | id                  | lemma        | gloss |
      | <suggestionId>      | <lemma>      | -     |
      | <otherSuggestionId> | <otherLemma> | -     |
    And the table "review.reviews" contains:
      | id              | public_id       | reviewed_term | status      | type    | stage            |
      | <reviewId>      | <publicId>      | <lemma>       | NEW         | UNKNOWN |                  |
      | <otherReviewId> | <otherPublicId> | <otherLemma>  | IN_PROGRESS | UNKNOWN | CHECKING_TEZAURS |
    And the table "review.review_suggestions" contains:
      | source_suggestion_id | review_id       |
      | <suggestionId>       | <reviewId>      |
      | <otherSuggestionId>  | <otherReviewId> |
    When I GET "/api/reviews?status=IN_PROGRESS"
    Then the response status is 200
    And the response contains:
      """
      {"items": [{"id": "<otherReviewId>"}], "totalItems": 1}
      """

    Examples:
      | reviewId                             | otherReviewId                        | suggestionId | otherSuggestionId | publicId  | otherPublicId | lemma | otherLemma |
      | 00000000-0000-0000-0000-000000000001 | 00000000-0000-0000-0000-000000000002 | 1            | 2                 | review001 | review002     | alfa  | beta       |

  Scenario: A shared review link survives a title change
    Given the table "incubator.suggestions" contains:
      | id | lemma | gloss       |
      | 1  | vārds | Skaidrojums |
    And the table "review.reviews" contains:
      | id                                   | public_id | reviewed_term | status      | type    | stage            |
      | 00000000-0000-0000-0000-000000000001 | review001 | vārds         | IN_PROGRESS | UNKNOWN | CHECKING_TEZAURS |
    And the table "review.review_suggestions" contains:
      | source_suggestion_id | review_id                            |
      | 1                    | 00000000-0000-0000-0000-000000000001 |
    When I POST "/api/reviews/00000000-0000-0000-0000-000000000001/term-correction" with:
      """
      {"reviewedTerm":"Labots vārds"}
      """
    Then the response status is 200
    And GET "/api/reviews/by-public-id/review001" returns 200
    And the response contains:
      """
      {"id":"00000000-0000-0000-0000-000000000001","publicId":"review001","reviewedTerm":"Labots vārds"}
      """

  Scenario: An unknown review link is rejected
    When I GET "/api/reviews/by-public-id/absent"
    Then the response status is 404

  Rule: The queue can be filtered by editor and status independently

    Background:
      Given the table "review.reviews" contains:
        | id                                   | public_id | reviewed_term | status      | type    | assignee |
        | 00000000-0000-0000-0000-000000000001 | review001 | alfa          | IN_PROGRESS | UNKNOWN | anna     |
        | 00000000-0000-0000-0000-000000000002 | review002 | alfa          | IN_PROGRESS | UNKNOWN | anna     |
        | 00000000-0000-0000-0000-000000000003 | review003 | alfa          | IN_PROGRESS | UNKNOWN | ilze     |
        | 00000000-0000-0000-0000-000000000004 | review004 | alfa          | COMPLETED   | UNKNOWN | anna     |
        | 00000000-0000-0000-0000-000000000005 | review005 | alfa          | COMPLETED   | UNKNOWN | maija    |
        | 00000000-0000-0000-0000-000000000006 | review006 | alfa          | IN_PROGRESS | UNKNOWN |          |

    Scenario: The editor options list each recorded editor once
      When I GET "/api/reviews/assignees"
      Then the response status is 200
      And the response contains:
        """
        ["anna", "ilze", "maija"]
        """

    Scenario Outline: An editor can filter the queue by one editor and an optional status
      When I GET "/api/reviews?assignee=anna&query=alfa&sort=<sort>&size=1&page=<page><statusFilter>"
      Then the response status is 200
      And the response contains:
        """
        {"items": [{"publicId": "<publicId>"}], "totalItems": <total>, "totalPages": <total>}
        """

      Examples:
        | sort             | page | statusFilter        | publicId  | total |
        | NEWEST           | 0    |                     | review001 | 3     |
        | LEMMA_GROUP_SIZE | 1    | &status=IN_PROGRESS | review002 | 2     |
        | LEMMA_GROUP_SIZE | 0    | &status=COMPLETED   | review004 | 1     |
