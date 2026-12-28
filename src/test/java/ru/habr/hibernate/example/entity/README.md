# Entity tests

Run:

```bash
mvn -Dtest='Entity*Test' test
```

`EntityEqualityTest` checks equality for transient and persisted IDs and ensures that assigning an ID does not change `hashCode()` or break `HashSet` lookup for each entity. `EntityRelationshipTest` checks both sides of the one-to-one, one-to-many and many-to-many relationships, including reassignment, removal, clearing and duplicate additions.
