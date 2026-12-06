Feature: Locking a review

  Background:
    Given the table "review.reviews" contains:
      | id                                   | public_id | reviewed_term | status      | type  | assignee  | editing_locked | stage          |
      | 00000000-0000-0000-0000-000000000001 | review001 | lemt          | IN_PROGRESS | ENTRY | redaktors | false          | CHECKING_USAGE |
      | 00000000-0000-0000-0000-000000000002 | review002 | lemt          | IN_PROGRESS | ENTRY | redaktors | true           | CHECKING_USAGE |
      | 00000000-0000-0000-0000-000000000003 | review003 | lemt          | IN_PROGRESS | ENTRY | anna      | true           | CHECKING_USAGE |
      | 00000000-0000-0000-0000-000000000004 | review004 | lemt          | IN_PROGRESS | ENTRY | anna      | false          | CHECKING_USAGE |

  Scenario Outline: The assigned editor can lock and unlock their review
    When I POST "/api/reviews/<reviewId>/lock" with:
      """
      {"locked": <locked>}
      """
    Then the response status is 200
    And the response contains:
      """
      {"assignee": "redaktors", "editingLocked": <locked>}
      """

    Examples:
      | reviewId                             | locked |
      | 00000000-0000-0000-0000-000000000001 | true   |
      | 00000000-0000-0000-0000-000000000002 | false  |

  Scenario: Another editor cannot unlock the review
    When I POST "/api/reviews/00000000-0000-0000-0000-000000000003/lock" with:
      """
      {"locked": false}
      """
    Then the response status is 409

  Scenario Outline: A lock protects saved examples from other editors
    When I POST "/api/reviews/<reviewId>/examples" with:
      """
      {"source": "EXTERNAL", "query": "lemt", "citation": "Viņš lemj.", "url": "https://example.lv"}
      """
    Then the response status is <status>

    Examples:
      | reviewId                             | status |
      | 00000000-0000-0000-0000-000000000002 | 200    |
      | 00000000-0000-0000-0000-000000000003 | 409    |
      | 00000000-0000-0000-0000-000000000004 | 200    |

  Scenario: Giving up a review clears the assignment and lock
    When I POST "/api/reviews/00000000-0000-0000-0000-000000000002/status" with:
      """
      {"status": "READY_FOR_REVIEW"}
      """
    Then the response status is 200
    And the response contains:
      """
      {"status": "READY_FOR_REVIEW", "assignee": null, "editingLocked": false}
      """
