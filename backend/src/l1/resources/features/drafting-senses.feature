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

  Scenario Outline: The configured two-example limit applies across sources
    When I POST "/api/reviews/<reviewId>/examples" with:
      """
      {"source": "CORPUS", "corpus": "<corpus>", "tokenNumber": <tokenNumber>, "query": "<lemma>", "citation": "<corpusCitation>", "url": "https://korpuss.lv"}
      """
    Then the response status is 200
    When I POST "/api/reviews/<reviewId>/examples" with:
      """
      {"source": "EXTERNAL", "query": "<lemma>", "citation": "<externalCitation>", "url": "https://example.lv"}
      """
    Then the response status is 409
    When I GET "/api/reviews/<reviewId>/examples?page=0&size=1"
    Then the response status is 200
    And the response contains:
      """
      {"page":0,"totalPages":2,"total":2,"items":[{"source":"EXTERNAL"}]}
      """
    When I GET "/api/reviews/<reviewId>/examples?page=1&size=1"
    Then the response status is 200
    And the response contains:
      """
      {"page":1,"totalPages":2,"total":2,"items":[{"source":"CORPUS","tokenNumber":<tokenNumber>}]}
      """

    Examples:
      | reviewId                             | corpus  | tokenNumber | lemma | corpusCitation | externalCitation |
      | 00000000-0000-0000-0000-000000000001 | LVK2022 | 200         | lemt  | Viņš lemj.     | Viņi lemj.       |

  Scenario Outline: Saved source counts match the filtered examples
    When I POST "/api/reviews/<reviewId>/examples" with:
      """
      {"source": "CORPUS", "corpus": "LVK2022", "tokenNumber": 200, "query": "lemt", "citation": "Viņš lemj.", "url": "https://korpuss.lv"}
      """
    Then the response status is 200
    When I GET "/api/reviews/<reviewId>/examples/stats?query=<query>"
    Then the response status is 200
    And the response contains:
      """
      <counts>
      """
    When I GET "/api/reviews/<reviewId>/examples?corpus=LVK2022&query=<query>"
    Then the response status is 200
    And the response contains:
      """
      {"total":1,"items":[{"corpus":"LVK2022","tokenNumber":200,"citation":"Viņš lemj."}]}
      """
    When I GET "/api/reviews/<reviewId>/examples?source=EXTERNAL&query=<query>"
    Then the response status is 200
    And the response contains:
      """
      {"items":<externalExamples>}
      """

    Examples:
      | reviewId                             | query | counts                                                                 | externalExamples        |
      | 00000000-0000-0000-0000-000000000001 |       | [{"id":"LVK2022","total":1},{"id":null,"total":1,"label":"Citi avoti"}]  | [{"source":"EXTERNAL"}] |
      | 00000000-0000-0000-0000-000000000001 | LEMT  | [{"id":"LVK2022","total":1}]                                           | []                      |
      | 00000000-0000-0000-0000-000000000001 | lemj  | [{"id":"LVK2022","total":1}]                                           | []                      |
      | 00000000-0000-0000-0000-000000000001 | viņš  | [{"id":"LVK2022","total":1},{"id":null,"total":1}]                       | [{"source":"EXTERNAL"}] |

  Scenario Outline: Bulk removal requires one source and preserves examples from other sources
    When I POST "/api/reviews/<reviewId>/examples" with:
      """
      {"source":"CORPUS","corpus":"<corpus>","tokenNumber":200,"query":"lemt","citation":"Viņš lemj.","url":"https://korpuss.lv"}
      """
    Then the response status is 200
    When I DELETE "/api/reviews/<reviewId>/examples"
    Then the response status is 400
    When I DELETE "/api/reviews/<reviewId>/examples?corpus=<corpus>&source=EXTERNAL"
    Then the response status is 400
    When I GET "/api/reviews/<reviewId>/examples"
    Then the response status is 200
    And the response contains:
      """
      {"total":2}
      """
    When I DELETE "/api/reviews/<reviewId>/examples?source=EXTERNAL"
    Then the response status is 204
    When I GET "/api/reviews/<reviewId>/examples"
    Then the response status is 200
    And the response contains:
      """
      {"total":1,"items":[{"source":"CORPUS","corpus":"<corpus>"}]}
      """

    Examples:
      | reviewId                             | corpus  |
      | 00000000-0000-0000-0000-000000000001 | LVK2022 |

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
    When I GET "/api/reviews/<reviewId>/senses/examples/stats"
    Then the response status is 200
    And the response contains:
      """
      {"total": 1, "unassigned": 1, "bySense": {}}
      """
    When I GET "/api/reviews/<reviewId>/examples?unassigned=true"
    Then the response status is 200
    And the response contains:
      """
      {"total":1,"items":[{"id":"<exampleId>","senseId":null}]}
      """
    When I PUT "/api/reviews/<reviewId>/examples/<exampleId>" with:
      """
      {"senseId": "<newSenseId>", "approved": true}
      """
    Then the response status is 200
    And the response contains:
      """
      {"id": "<exampleId>", "senseId": "<newSenseId>", "approved": true}
      """
    When I GET "/api/reviews/<reviewId>/senses/examples/stats"
    Then the response status is 200
    And the response contains:
      """
      {"total": 1, "unassigned": 0, "bySense": {"<newSenseId>": 1}}
      """
    When I GET "/api/reviews/<reviewId>/senses/<newSenseId>/examples?approvedOnly=true"
    Then the response status is 200
    And the response contains:
      """
      {"total":1,"approvedTotal":1,"items":[{"id":"<exampleId>","senseId":"<newSenseId>"}]}
      """
    When I GET "/api/reviews/<reviewId>/examples?unassigned=true"
    Then the response status is 200
    And the response contains:
      """
      {"total":0,"items":[]}
      """

    Examples:
      | reviewId                             | newSenseId                           | exampleId                            |
      | 00000000-0000-0000-0000-000000000001 | 00000000-0000-0000-0000-000000000303 | 00000000-0000-0000-0000-000000000401 |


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
