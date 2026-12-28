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

## Named realizations

- A Boolean algebra realizes a bounded distributive lattice through AND, OR, zero and one.
- A semilattice with an identity realizes a commutative monoid. Row 8 makes the identity optional.
- A semimodule action restricts to an action of the multiplicative scalar monoid. The monoid role names the form on the scalar carrier.

## Existing branches to retain

- graph_theory → directed_graph_theory → directed_labeled_graph_theory and boolean_graph_theory.
- rig_theory → tensor_theory.

## Follow-up checklist

1. [x] Declare the additive group of a ring as commutative_group_theory. Bind op to add, id to zero, and inv to the carrier's add_group.inv.
2. [x] Declare the bounded lattice of a Boolean algebra. Bind meet to and, join to or, bottom to zero, and top to one. Reuse the lattice laws and retain the Boolean complement and distributivity rules.
3. [x] Declare the commutative monoid of a semilattice when it supplies an identity. Bind op and id directly.
4. [x] Expose the induced poset of a semilattice. Bind leq and geq explicitly. For the meet reading, a ≤ b iff op(a,b) = a. For the join reading, a ≤ b iff op(a,b) = b. Check that both readings agree in a lattice, including on incomparable pairs.
5. [x] Connect action_theory to monoid_action_theory by identifying the multiplicative monoid on the scalar sort. Verify that forgetting scalar addition preserves the action, its unit, and its laws on the carrier.
6. [x] Provide a runnable mtron query that displays parent edges and named theory realizations with their role maps. Show scalar-carrier references in context using URI rotation and int's add_monoid.

Original row 3 (ring and near-ring) remains deferred for design discussion. Batch verification after the edits when requested.

## Inspecting the relationships in mtron

The inspection record is keyed by theory address. Each entry gives the nominal parent under `tid` and the named realizations with their role maps under `theory`. An empty component record means the type declares no components along its refinement chain.

```mtron
</m/theory/+>.components()
</m/theory/boolean_theory>.components()
```

URI rotation names the integer monoid that acts on URIs. The first lookup returns `add_monoid`. The second shows its `op` and `id`.

```mtron
*uri?decq.>>theory/monoid_action_a/monoid
*int?decq.>>theory/add_monoid
*uri?decq.>>theory/monoid_action_a.verify(carriers=>[uri::T,int::T],samples=>[[<a/b>,<c/d>],[0,1]])
```

For a semimodule, `scalar_add` binds scalar addition and `monoid` names scalar multiplication on the second carrier. The projection preserves the action, carrier addition and carrier zero. Its carrier identity is `id()`. A full verification requires the scalar monoid. URI selection currently lacks one for unrestricted masks. For example, its composition implementation has no product for `[e,_]` followed by `[g]`.
