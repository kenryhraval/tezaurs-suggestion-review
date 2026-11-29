Feature: Drafting senses

  Background:
    Given the table "dict.entries" contains:
      | id  | type_id | homonym_no | heading |
      | 100 | 1       | 1          | lemt    |
    And the table "dict.senses" contains:
      | id  | entry_id | parent_sense_id | gloss                 | order_no |
      | 300 | 100      |                 | Pieņemt lēmumu.       | 1        |
      | 301 | 100      | 300             | Pieņemt lēmumu tiesā. | 1        |
    And the table "incubator.suggestions" contains:
      | id | lemma | gloss            |
      | 1  | lemt  | Izšķirt likteni. |
    And the table "review.cases" contains:
      | id                                   | public_id | reviewed_term | status      | type  | matched_entry_id |
      | 00000000-0000-0000-0000-000000000001 | case001   | lemt          | IN_PROGRESS | SENSE | 100              |
    And the table "review.case_suggestions" contains:
      | source_suggestion_id | case_id                              |
      | 1                    | 00000000-0000-0000-0000-000000000001 |
    And the table "review.senses" contains:
      | id                                   | case_id                              | target_entry_id | parent_sense_id                      | gloss                 | existing_sense_id | order_no |
      | 00000000-0000-0000-0000-000000000301 | 00000000-0000-0000-0000-000000000001 | 100             |                                      | Pieņemt lēmumu.       | 300               | 1        |
      | 00000000-0000-0000-0000-000000000302 | 00000000-0000-0000-0000-000000000001 | 100             | 00000000-0000-0000-0000-000000000301 | Pieņemt lēmumu tiesā. | 301               | 2        |
      | 00000000-0000-0000-0000-000000000303 | 00000000-0000-0000-0000-000000000001 | 100             |                                      | Izšķirt likteni.      |                   | 3        |
    And the table "review.examples" contains:
      | id                                   | case_id                              | source   | search_query | citation                    | url                |
      | 00000000-0000-0000-0000-000000000401 | 00000000-0000-0000-0000-000000000001 | EXTERNAL | lemt         | Viņš lēma par mūsu likteni. | https://example.lv |

  Scenario Outline: Saved examples from different sources can be paginated
    Given I POST "/api/reviews/<reviewId>/examples" with:
      """
      {"source": "CORPUS", "corpus": "LVK2022", "tokenNumber": 200, "query": "lemt", "citation": "Viņš lemj.", "url": "https://korpuss.lv"}
      """
    And I POST "/api/reviews/<reviewId>/examples" with:
      """
      {"source": "EXTERNAL", "query": "lemt", "citation": "Viņi lemj.", "url": "https://example.lv"}
      """
    When I GET "/api/reviews/<reviewId>/examples?page=<page>&size=1"
    Then the response status is 200
    And the response contains:
      """
      {"page": <page>, "totalPages": 3, "total": 3, "items": [<example>]}
      """

    Examples:
      | reviewId                             | page | example                                    |
      | 00000000-0000-0000-0000-000000000001 | 0    | {"source": "EXTERNAL"}                     |
      | 00000000-0000-0000-0000-000000000001 | 1    | {"source": "CORPUS", "tokenNumber": 200}   |

  Scenario Outline: Saved example counts reflect the search query
    Given the table "review.examples" contains:
      | id                                   | case_id    | source | corpus  | token_number | search_query | citation   | url                |
      | 00000000-0000-0000-0000-000000000402 | <reviewId> | CORPUS | LVK2022 | 200          | lemt         | Viņš lemj. | https://korpuss.lv |
    When I GET "/api/reviews/<reviewId>/examples/stats?query=<query>"
    Then the response status is 200
    And the response contains:
      """
      <counts>
      """

    Examples:
      | reviewId                             | query | counts                                                                           |
      | 00000000-0000-0000-0000-000000000001 |       | [{"id": "LVK2022", "total": 1}, {"id": null, "total": 1, "label": "Citi avoti"}] |
      | 00000000-0000-0000-0000-000000000001 | LEMT  | [{"id": "LVK2022", "total": 1}]                                                  |
      | 00000000-0000-0000-0000-000000000001 | lemj  | [{"id": "LVK2022", "total": 1}]                                                  |
      | 00000000-0000-0000-0000-000000000001 | viņš  | [{"id": "LVK2022", "total": 1}, {"id": null, "total": 1}]                        |

  Scenario Outline: Saved examples can be filtered by source and text
    Given the table "review.examples" contains:
      | id                                   | case_id    | source | corpus  | token_number | search_query | citation   | url               |
      | 00000000-0000-0000-0000-000000000402 | <reviewId> | CORPUS | LVK2022 | 200          | lemt         | Viņš lemj. | https://korpuss.lv |
    When I GET "/api/reviews/<reviewId>/examples?<source>&query=<query>"
    Then the response status is 200
    And the response contains:
      """
      {"total": <total>, "items": <items>}
      """

    Examples:
      | reviewId                             | source          | query | total | items                                                                  |
      | 00000000-0000-0000-0000-000000000001 | corpus=LVK2022  | LEMT  | 1     | [{"corpus": "LVK2022", "tokenNumber": 200, "citation": "Viņš lemj."}]      |
      | 00000000-0000-0000-0000-000000000001 | corpus=LVK2022  | lemj  | 1     | [{"corpus": "LVK2022", "tokenNumber": 200}]                             |
      | 00000000-0000-0000-0000-000000000001 | source=EXTERNAL | viņš  | 1     | [{"source": "EXTERNAL"}]                                               |
      | 00000000-0000-0000-0000-000000000001 | source=EXTERNAL | LEMT  | 0     | []                                                                     |
      | 00000000-0000-0000-0000-000000000001 | source=EXTERNAL | lemj  | 0     | []                                                                     |

  Scenario Outline: Bulk removal requires a single source
    When I DELETE "/api/reviews/<reviewId>/examples<sourceSelection>"
    Then the response status is 400

    Examples:
      | reviewId                             | sourceSelection                 |
      | 00000000-0000-0000-0000-000000000001 |                                 |
      | 00000000-0000-0000-0000-000000000001 | ?corpus=LVK2022&source=EXTERNAL |

  Scenario Outline: Bulk removal preserves examples from other sources
    Given the table "review.examples" contains:
      | id                                   | case_id    | source | corpus  | token_number | search_query | citation   | url                |
      | 00000000-0000-0000-0000-000000000402 | <reviewId> | CORPUS | LVK2022 | 200          | lemt         | Viņš lemj. | https://korpuss.lv |
    And I DELETE "/api/reviews/<reviewId>/examples?source=EXTERNAL"
    When I GET "/api/reviews/<reviewId>/examples"
    Then the response status is 200
    And the response contains:
      """
      {"total": 1, "items": [{"source": "CORPUS", "corpus": "LVK2022"}]}
      """

    Examples:
      | reviewId                             |
      | 00000000-0000-0000-0000-000000000001 |

  Scenario Outline: Senses have at most two levels
    When I POST "/api/reviews/<reviewId>/senses" with:
      """
      {"gloss": "<gloss>", "parentSenseId": "<childSenseId>"}
      """
    Then the response status is 409

    Examples:
      | reviewId                             | childSenseId                         | gloss            |
      | 00000000-0000-0000-0000-000000000001 | 00000000-0000-0000-0000-000000000302 | Trešais līmenis. |

  Scenario Outline: Existing Tēzaurs senses are read-only
    When I PUT "/api/reviews/<reviewId>/senses/<parentSenseId>" with:
      """
      {"gloss": "<gloss>"}
      """
    Then the response status is 409

    Examples:
      | reviewId                             | parentSenseId                        | gloss             |
      | 00000000-0000-0000-0000-000000000001 | 00000000-0000-0000-0000-000000000301 | Cits skaidrojums. |

  Scenario Outline: An example is approved for the sense it illustrates
    When I PUT "/api/reviews/<reviewId>/examples/<exampleId>" with:
      """
      {"senseId": "<newSenseId>", "approved": true}
      """
    Then the response status is 200
    And the response contains:
      """
      {"id": "<exampleId>", "senseId": "<newSenseId>", "approved": true}
      """

    Examples:
      | reviewId                             | newSenseId                           | exampleId                            |
      | 00000000-0000-0000-0000-000000000001 | 00000000-0000-0000-0000-000000000303 | 00000000-0000-0000-0000-000000000401 |

  Scenario Outline: An example is listed as unassigned before it is approved
    When I GET "/api/reviews/<reviewId>/<path>"
    Then the response status is 200
    And the response contains:
      """
      <expected>
      """

    Examples:
      | reviewId                             | path                     | expected                                                                                       |
      | 00000000-0000-0000-0000-000000000001 | senses/examples/stats    | {"total": 1, "unassigned": 1, "bySense": {}}                                                   |
      | 00000000-0000-0000-0000-000000000001 | examples?unassigned=true | {"total": 1, "items": [{"id": "00000000-0000-0000-0000-000000000401", "senseId": null}]}       |

  Scenario Outline: Assigning an example changes its sense and unassigned lists
    Given I PUT "/api/reviews/<reviewId>/examples/<exampleId>" with:
      """
      {"senseId": "<newSenseId>", "approved": true}
      """
    When I GET "/api/reviews/<reviewId>/<path>"
    Then the response status is 200
    And the response contains:
      """
      <expected>
      """

    Examples:
      | reviewId                             | newSenseId                           | exampleId                            | path                                                                   | expected                                                                                                            |
      | 00000000-0000-0000-0000-000000000001 | 00000000-0000-0000-0000-000000000303 | 00000000-0000-0000-0000-000000000401 | senses/examples/stats                                                  | {"total": 1, "unassigned": 0, "bySense": {"00000000-0000-0000-0000-000000000303": 1}}                               |
      | 00000000-0000-0000-0000-000000000001 | 00000000-0000-0000-0000-000000000303 | 00000000-0000-0000-0000-000000000401 | senses/00000000-0000-0000-0000-000000000303/examples?approvedOnly=true | {"total": 1, "approvedTotal": 1, "items": [{"id": "00000000-0000-0000-0000-000000000401", "approved": true}]}       |
      | 00000000-0000-0000-0000-000000000001 | 00000000-0000-0000-0000-000000000303 | 00000000-0000-0000-0000-000000000401 | examples?unassigned=true                                               | {"total": 0, "items": []}                                                                                           |

  Scenario Outline: A review cannot be completed without an approved new sense
    When I POST "/api/reviews/<reviewId>/status" with:
      """
      {"status": "COMPLETED"}
      """
    Then the response status is 409

    Examples:
      | reviewId                             |
      | 00000000-0000-0000-0000-000000000001 |


  Scenario Outline: A review with an approved new sense can be completed
    Given I PUT "/api/reviews/<reviewId>/senses/<newSenseId>" with:
      """
      {"gloss": "<gloss>", "approved": true}
      """
    When I POST "/api/reviews/<reviewId>/status" with:
      """
      {"status": "COMPLETED"}
      """
    Then the response status is 200
    And the response contains:
      """
      {"status": "COMPLETED"}
      """

    Examples:
      | reviewId                             | newSenseId                           | gloss            |
      | 00000000-0000-0000-0000-000000000001 | 00000000-0000-0000-0000-000000000303 | Izšķirt likteni. |
