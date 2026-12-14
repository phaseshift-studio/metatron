# Theory relationships

Working list for the hierarchy discussion. A refinement inherits laws. A role binding identifies the operation or carrier that realizes another theory. The mtron tid() query shows the nominal parent only.

| # | Theories | Relationship to preserve |
|---|---|---|
| 1 | ring, field | Every field realizes a ring. Its nonzero elements form a commutative multiplicative group, and zero and one are distinct. |
| 2 | rig, ring | Every ring realizes a rig. Its addition also has inverses. The ring binds its add and zero and reads the inverse from the carrier’s add_group. |
| 3 | near-ring, ring | Every ring also realizes a near-ring. Keep both relationships from rows 2 and 3 visible. Deferred for discussion. |
| 4 | monoid action, monoid | The scalar sort supplies a named monoid instance. The action has signature X × S → X. |
| 5 | magma, monoid, commutative monoid | The existing nominal chain adds associativity and identity, then commutativity. |
| 6 | group, commutative monoid, commutative group | Group already refines monoid. A commutative group realizes both group and commutative monoid. commutative_group_theory extends group_theory with the executable law op(a,b) = op(b,a). |
| 7 | Boolean algebra, magma | Both AND and OR give magma instances. Preserve the choice of operation in the binding. |
| 8 | lattice, semilattice | Meet and join each give a semilattice. Absorption relates the two operations. Both semilattices bind op. A present top binds the meet identity, and a present bottom binds the join identity. |
| 9 | lattice, bounded lattice | bounded_lattice_theory refines lattice_theory and requires both bounds. top is the meet identity and bottom is the join identity. Regression cases cover either bound missing or bound to the wrong value. |
| 10 | poset, semilattice, lattice | Meet induces a ≤ b iff meet(a,b) = a. Join induces a ≤ b iff join(a,b) = b. Absorption makes the orders agree in a lattice. Executable poset motifs check reflexivity, antisymmetry and transitivity of the semilattice relation and agreement of the two lattice readings. poset_theory accepts binary leq and geq predicates and checks their converse when both are bound. The comparator retains its unary order projection. |

## Other relationships to discuss

- A Boolean algebra realizes a bounded distributive lattice through AND, OR, zero and one.
- A semilattice with an identity realizes a commutative monoid. Row 8 makes the identity optional.
- A semimodule action restricts to an action of the multiplicative scalar monoid. Check how action_theory would name that monoid instance.

## Existing branches to retain

- graph_theory → binary_graph_theory → labeled_binary_graph_theory and boolean_graph_theory.
- rig_theory → tensor_theory.
