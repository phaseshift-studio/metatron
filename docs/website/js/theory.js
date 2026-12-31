// Enhance the generated reference. Every definition, binding and rule is readable without scripting.
(() => {
    const root = document.querySelector('.theory-doc');
    if (!root) return;
    const filter = root.querySelector('.filter');
    if (filter) {
        filter.hidden = false;
        const entries = [...root.querySelectorAll('[data-entry]')].reverse();
        filter.querySelector('input').addEventListener('input', event => {
            const term = event.target.value.trim().toLowerCase().replaceAll(' ', '_');
            for (const entry of entries) {
                const text = entry.textContent.toLowerCase().replaceAll(' ', '_');
                entry.hidden = !text.includes(term);
            }
            root.querySelector('[role=status]').hidden = entries.some(entry => !entry.hidden);
        });
    }

    const models = [...root.querySelectorAll('[data-carrier]')];
    const picker = root.querySelector('#instances select');
    const url = new URL(window.location.href);
    const include = root.querySelector('#instances input');
    const bindings = [...root.querySelectorAll('.law details pre code')].map(code => {
        const preview = document.createElement('div');
        preview.className = 'interpretation';
        code.closest('pre').after(preview);
        return {rule: code.textContent, preview};
    });
    // Use the original expression even if the syntax highlighter later adds markup.
    for (const check of root.querySelectorAll('.check')) {
        const expression = check.querySelector('code').textContent;
        const copy = document.createElement('button');
        copy.type = 'button';
        copy.textContent = 'Copy check';
        copy.addEventListener('click', async () => {
            try {
                await navigator.clipboard.writeText(expression);
                copy.textContent = 'Copied';
            } catch {
                const range = document.createRange();
                range.selectNodeContents(check.querySelector('code'));
                window.getSelection().removeAllRanges();
                window.getSelection().addRange(range);
                copy.textContent = 'Selected · copy manually';
            }
        });
        check.querySelector('pre').before(copy);
    }
    const example = root.querySelector('[data-example]');
    const name = example?.dataset.example || '';
    const controls = example?.querySelector('.controls');
    const figure = example?.querySelector('.figure-area');
    const choices = {};
    function choice(label, key, options) {
        const wrapper = document.createElement('label');
        wrapper.textContent = label;
        const select = document.createElement('select');
        for (const text of options) {
            const option = document.createElement('option');
            option.textContent = text;
            select.append(option);
        }
        choices[key] = select;
        select.addEventListener('change', draw);
        wrapper.append(select);
        controls.append(wrapper);
        return select;
    }

    const monoids = ['String concatenation', 'Integer addition', 'Integer multiplication'];
    const forms = ['/m/str/add_monoid', '/m/int/add_monoid', '/m/int/mul_monoid'];
    const graph = name.endsWith('graph');
    const group = name.endsWith('group');
    const subset = ['poset', 'lattice', 'bounded_lattice', 'semilattice'].includes(name);
    if (graph) {
        choice('Edges', 'edges', ['Parallel edges', 'One edge', 'Loop', 'Opposite edges']);
        choice('Start', 'vertex', ['A', 'B']);
        choice('Traversal', 'step', name === 'graph' ? ['incE', 'adjV', 'incV'] :
            ['out', 'in', 'outE', 'inE', 'incE', 'adjV', 'outV', 'inV', 'incV']);
        if (name === 'directed_labeled_graph') choice('Label', 'label', ['Any', 'x', 'y']);
    } else if (subset) {
        choice('X', 'x', ['{a}', '{b}', '∅', '{a,b}']);
        choice('Y', 'y', ['{b}', '{a}', '∅', '{a,b}']);
    } else if (name === 'boolean') {
        choice('x', 'x', ['true', 'false']);
        choice('y', 'y', ['false', 'true']);
    } else if (name === 'magma' || name.endsWith('monoid') || group) {
        choice('Worked example', 'op', group ? ['Integer addition'] : monoids);
        if (group) choices.op.parentElement.hidden = true;
        choice('Evaluate', 'side', group ? ['Cancel on the right', 'Cancel on the left'] : ['Left pair first', 'Right pair first']);
    } else if (name === 'tensor') {
        choice('Path', 'path', ['Forward', 'Converse']);
    } else if (name.endsWith('action')) {
        choice('First scalar', 'first', ['2', '3', '1']);
        choice('Second scalar', 'second', ['3', '2', '1']);
    } else if (example) {
        choice('Factor', 'factor', name === 'polynomial' ? ['x', '2x', '3x'] : ['2', '3', '0']);
        choice('Expression', 'expression', ['Expanded', 'Factored']);
    }

    function line(text, kind = '') {
        const p = document.createElement('p');
        p.className = kind;
        p.textContent = text;
        figure.append(p);
    }

    function diagram(label, content, height = 136) {
        // Only local constants and computed coordinates enter the drawing.
        figure.innerHTML = '<svg viewBox="0 0 360 ' + height + '" role="img" xmlns="http://www.w3.org/2000/svg">' + content + '</svg>';
        figure.firstChild.setAttribute('aria-label', label);
    }

    function node(x, y, text, active) {
        return '<g class="' + (active ? 'chosen' : '') + '"><circle cx="' + x + '" cy="' + y +
            '" r="19"/><text x="' + x + '" y="' + (y + 5) + '">' + text + '</text></g>';
    }

    function drawGraph() {
        const shape = choices.edges.selectedIndex;
        const step = choices.step.value;
        const undirected = name === 'graph';
        const loop = shape === 2;
        const edges = [['A', loop ? 'A' : 'B', 'x', 'e₁']];
        if (shape === 0 || shape === 3) edges.push(shape === 0 ? ['A', 'B', 'y', 'e₂'] : ['B', 'A', 'y', 'e₂']);
        const selected = edges.filter(e => !choices.label?.selectedIndex || choices.label.value === e[2]);
        const endStep = ['outV', 'inV', 'incV'].includes(step);
        const edgeInput = choices.vertex.selectedIndex;
        choices.vertex.parentElement.firstChild.textContent = endStep ? 'Edge' : 'Start';
        [...choices.vertex.options].forEach((option, i) => {
            option.textContent = endStep ? ['e₁', 'e₂'][i] : ['A', 'B'][i];
            option.disabled = endStep && i >= edges.length;
        });
        const input = endStep ? edges[edgeInput] || edges[0] : null;
        if (endStep && !edges[edgeInput]) choices.vertex.selectedIndex = 0;
        const vertex = choices.vertex.selectedIndex ? 'B' : 'A';
        const matches = [];
        const results = [];
        for (const e of selected) {
            if (endStep) {
                if (e !== input) continue;
                matches.push(e[3]);
                if (step !== 'inV') results.push(e[0]);
                if (step !== 'outV') results.push(e[1]);
            } else {
                if (e[0] === vertex && step !== 'inE' && step !== 'in') {
                    matches.push(e[3]);
                    results.push(step.endsWith('E') ? e[3] : e[1]);
                }
                if (e[1] === vertex && !step.startsWith('out')) {
                    matches.push(e[3]);
                    results.push(step.endsWith('E') ? e[3] : e[0]);
                }
            }
        }
        let svg = '<defs><marker id="tip" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="5" markerHeight="5" orient="auto"><path d="M0 0L10 5L0 10Z" fill="currentColor"/></marker></defs>';
        edges.forEach((e, i) => {
            const d = loop ? 'M54 68 C0 -12 140 -12 80 68' : shape === 1 ? 'M87 82 H273' :
                !i ? 'M84 73 Q180 -8 276 73' : shape === 3 ? 'M276 91 Q180 157 84 91' : 'M84 91 Q180 157 276 91';
            svg += '<g class="' + (matches.includes(e[3]) ? 'chosen' : '') + '"><path class="edge" d="' + d + '"' +
                (undirected ? '' : ' marker-end="url(#tip)"') + '/><text x="' + (loop ? 119 : 180) + '" y="' +
                (i ? 144 : shape === 1 ? 70 : 24) + '">' + e[3] + (choices.label ? ' · ' + e[2] : '') + '</text></g>';
        });
        const from = endStep ? input[3] : vertex;
        const result = results.join(', ') || '∅';
        diagram('Edges ' + edges.map(e => e[3] + ' from ' + e[0] + ' to ' + e[1]).join(', '),
            svg + node(67, 82, 'A', from === 'A') + node(293, 82, 'B', from === 'B'), 155);
        line(step + '(' + from + ') = ' + result, 'math');
        if (step === 'out' || step === 'in')
            line(vertex + ' → ' + step + 'E → ' + (matches.join(', ') || '∅') + ' → ' + (step === 'out' ? 'inV' : 'outV') + ' → ' + result);
        line(loop ? 'A loop contributes two incidences at A, one at each end.' :
            shape === 0 ? 'Two edges share the same ends. This example violates boolean_adjacency.' :
            'Each ordered pair occurs at most once.');
    }

    function draw() {
        if (!example) return;
        figure.replaceChildren();
        if (graph) drawGraph();
        else if (choices.op) {
            const i = monoids.indexOf(choices.op.value);
            const [a, b, c, op, id, result] = [["'a'", "'b'", "'c'", '+', "''", "'abc'"],
                ['2', '3', '4', '+', '0', '9'], ['2', '3', '4', '×', '1', '24']][i];
            const right = choices.side.selectedIndex;
            const pair = right ? 234 : 126;
            const top = right ? 72 : 288;
            if (group) {
                const x = right ? '−2' : '2', y = right ? '2' : '−2';
                diagram('Add two inverse elements to obtain zero',
                    '<path class="edge" d="M112 28 L180 106 L248 28"/>' +
                    node(112, 28, x) + node(248, 28, y) + node(180, 106, '0', true));
                line(x + ' + ' + y + ' = 0', 'math');
                line('The additive inverse of 2 is −2. Adding the inverse on either side gives the identity.');
                return;
            }
            diagram('Combine the ' + (right ? 'right' : 'left') + ' pair first',
                '<path class="edge" d="M72 22 L' + (right ? '180 130' : '126 76') + ' M180 22 L' + pair +
                ' 76 L180 130 L' + top + ' 22 M288 22 L' + (right ? '234 76' : '180 130') + '"/>' +
                node(72, 22, a) + node(180, 22, b) + node(288, 22, c) + node(pair, 76, op, true) + node(180, 130, op), 154);
            line((right ? a + ' ' + op + ' (' + b + ' ' + op + ' ' + c + ')' : '(' + a + ' ' + op + ' ' + b + ') ' + op + ' ' + c) + ' = ' + result, 'math');
            line(i ? '2 ' + op + ' 3 = 3 ' + op + ' 2. The monoid laws alone do not guarantee this.' :
                "‘ab’ ≠ ‘ba’. Concatenation is associative, but fails the commutativity check.");
            if (name !== 'magma') line('Identity · ' + a + ' ' + op + ' ' + id + ' = ' + a + '     Rewrite · ' + (i === 2 ? 'mult' : 'plus') + '(' + id + ') ⇝ id()', 'math');
        } else if (subset) {
            const labels = ['∅', '{a}', '{b}', '{a,b}'];
            const x = labels.indexOf(choices.x.value), y = labels.indexOf(choices.y.value);
            diagram('Subset order from the empty set to the full set',
                '<path class="edge" d="M180 25 L100 82 L180 140 L260 82Z"/>' +
                [[180,140],[100,82],[260,82],[180,25]].map(([a,b],i) => node(a,b,labels[i],i === x || i === y)).join(''), 165);
            line('X ∩ Y = ' + labels[x & y] + '      X ∪ Y = ' + labels[x | y], 'math');
            line('X ⊆ Y is ' + ((x & y) === x) + '. Inclusion orders these subsets.');
        } else if (name === 'boolean') {
            const x = choices.x.value === 'true', y = choices.y.value === 'true';
            line('x ∧ y = ' + (x && y) + '     x ∨ y = ' + (x || y) + '     ¬x = ' + !x, 'math');
            line('x ∧ ¬x = false     x ∨ ¬x = true', 'math');
        } else if (name === 'tensor') {
            line(choices.path.selectedIndex ? 'C ── Tᵀ ──► B ── Sᵀ ──► A' : 'A ── S ──► B ── T ──► C', 'math');
            line('(S · T)ᵀ = Tᵀ · Sᵀ', 'math');
        } else if (choices.first) {
            const s = Number(choices.first.value), t = Number(choices.second.value);
            if (name === 'right_monoid_action') {
                line('4 → ' + (4 + s) + ' → ' + (4 + s + t), 'math');
                line('(4 + ' + s + ') + ' + t + ' = 4 + ' + (s + t) + '. The additive identity 0 leaves 4 unchanged.');
                return;
            }
            line('4 → ' + 4*s + ' → ' + 4*s*t, 'math');
            line('(4 × ' + s + ') × ' + t + ' = 4 × ' + (s*t) + '. Here the scalars act by multiplication.');
        } else {
            const a = choices.factor.value;
            const polynomial = name === 'polynomial';
            const left = a + (polynomial ? ' · (x + 3)' : ' × (3 + 4)');
            const right = polynomial ? (a === 'x' ? '' : a[0]) + 'x² + ' + 3 * (a === 'x' ? 1 : Number(a[0])) + 'x' : (a*3) + ' + ' + (a*4);
            line(choices.expression.selectedIndex ? left : right, 'math');
            line(left + ' = ' + right + (polynomial ? '' : ' = ' + a*7));
        }
    }

    function selectInstance(index, update) {
        if (!picker || index < 0) return;
        const selected = models[index];
        picker.selectedIndex = index;
        models.forEach(model => model.hidden = model !== selected);
        const {carrier, form} = selected.dataset;
        const roles = new Map([...selected.querySelectorAll('dt')].map(term => {
            const {binding, value} = term.nextElementSibling.dataset;
            // A Java instruction serializes as its full contract. Use the invocation in a value position.
            return [term.textContent, {binding, value: value.endsWith('{<j>}') ? binding + '()' : value}];
        }));
        for (const {rule, preview} of bindings) {
            const bound = rule.replace(/(\*?)\$(\w+)/g, (token, star, role) => {
                const entry = roles.get(role);
                return entry ? (star ? entry.value : entry.binding) : token;
            });
            preview.hidden = bound === rule;
            preview.textContent = 'With ' + carrier + ' · ' + form + '     ' + bound;
        }
        const rewrite = root.querySelector('.rewrites');
        if (rewrite && roles.has('op') && roles.has('id')) {
            let result = rewrite.querySelector('.interpretation');
            if (!result) {
                result = document.createElement('div');
                result.className = 'interpretation';
                rewrite.append(result);
            }
            result.textContent = carrier + ' · ' + form + '     ' + roles.get('op').binding + '(' + roles.get('id').value + ') ⇝ id()';
        }
        const sample = forms.indexOf(carrier + '/' + form);
        if (name === 'monoid') {
            if (sample >= 0) choices.op.selectedIndex = sample;
            // Retain the example when trying a stronger law, without claiming a new declaration.
            for (const link of root.querySelectorAll('.links a[href^="commutative_monoid.html"]')) {
                link.href = 'commutative_monoid.html' + (sample >= 0 ? '?example=' + sample : '');
            }
        }
        if (update) {
            const current = new URL(window.location.href);
            current.searchParams.set('type', carrier);
            current.searchParams.set('form', form);
            window.history.replaceState(null, '', current);
        }
        draw();
    }
    if (picker) {
        picker.parentElement.hidden = false;
        picker.addEventListener('change', () => selectInstance(picker.selectedIndex, true));
        const requested = models.findIndex(m => m.dataset.carrier === url.searchParams.get('type') && m.dataset.form === url.searchParams.get('form'));
        const preferred = models.findIndex(m => m.querySelector('.check'));
        const initial = requested >= 0 ? requested : Math.max(0, preferred);
        if (include) {
            include.parentElement.hidden = false;
            include.checked = models[initial].dataset.inherited === 'true';
            const filterOptions = () => {
                models.forEach((model, index) => {
                    picker.options[index].hidden = !include.checked && model.dataset.inherited === 'true';
                });
                if (picker.selectedOptions[0]?.hidden) selectInstance(0, true);
            };
            filterOptions();
            include.addEventListener('change', filterOptions);
        }
        selectInstance(initial, false);
        if (name === 'monoid') choices.op.addEventListener('change', () =>
            selectInstance(models.findIndex(m => m.dataset.carrier + '/' + m.dataset.form === forms[choices.op.selectedIndex]), true));
    }
    if (name === 'commutative_monoid')
        choices.op.selectedIndex = /^[012]$/.test(url.searchParams.get('example')) ? Number(url.searchParams.get('example')) : 1;
    if (example) example.hidden = false;
    draw();
})();
