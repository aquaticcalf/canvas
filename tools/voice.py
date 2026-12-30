#!/usr/bin/env python3
"""Makes the voice model sound the same everywhere: tools/voice.py in.onnx out.onnx

Its small whole-number filters come out wrong in the runtime the app uses, so they become ordinary
filters again when the model is opened. The file stays as small as it was."""
import sys, onnx
from onnx import helper, numpy_helper, TensorProto
m = onnx.load(sys.argv[1]); g = m.graph; made = {o: n for n in g.node for o in n.output}; users = {}
for n in g.node:
    for i in n.input: users.setdefault(i, []).append(n)
init = {i.name: i for i in g.initializer}; out = []; swap = {}
for n in g.node:
    if n.op_type != 'ConvInteger': continue
    x = made[n.input[0]]; assert x.op_type == 'DynamicQuantizeLinear'; cast, = users[n.output[0]]; assert cast.op_type == 'Cast'; mul, = users[cast.output[0]]; assert mul.op_type == 'Mul'
    by = [i for i in mul.input if i != cast.output[0]][0]; both = made[by]; assert both.op_type == 'Mul' and x.output[1] in both.input, both
    size = [i for i in both.input if i != x.output[1]][0]; assert size in init; zero = n.input[3] if len(n.input) > 3 else ''
    swap[mul.output[0]] = [helper.make_node('DequantizeLinear', [n.input[1], size] + ([zero] if zero else []), [mul.output[0] + '_w']), helper.make_node('Conv', [x.input[0], mul.output[0] + '_w'], [mul.output[0]], name=n.name + '_plain', **{a.name: helper.get_attribute_value(a) for a in n.attribute})]
for n in g.node:
    if n.output[0] in swap: out += swap[n.output[0]]
    else: out.append(n)
# What nobody needs any more goes.
keep = {o.name for o in g.output}
while True:
    used = {i for n in out for i in n.input} | keep | {i for n in out for a in n.attribute for s in ([a.g] if a.type == onnx.AttributeProto.GRAPH else []) for k in s.node for i in k.input} | {o.name for n in out for a in n.attribute if a.type == onnx.AttributeProto.GRAPH for o in a.g.output}; less = [n for n in out if any(o in used for o in n.output)]
    if len(less) == len(out): break
    out = less
for n in out:
    if n.op_type == 'DequantizeLinear' and init[n.input[1]].dims and len(init[n.input[1]].dims) == 1 and init[n.input[1]].dims[0] > 1: n.attribute.append(helper.make_attribute('axis', 0))
del g.node[:]; g.node.extend(out); onnx.save(m, sys.argv[2]); print(len(swap), 'filters')
