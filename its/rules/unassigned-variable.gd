func f(cond):
	var early
	print(early)  # Noncompliant
	early = 1
	print(early)
	var node: Node
	node.free()  # Noncompliant
	var branch
	if cond:
		branch = 1
	print("source order counts: ", branch)
	var itself
	itself = [itself]  # Noncompliant
	var total: int
	print("starts at 0: ", total)
	total += 1  # Noncompliant
	total += 1
	var callback
	callback = func(): return callback
	var silenced
	@warning_ignore("unassigned_variable")
	print(silenced)
	var also_silenced: int
	@warning_ignore("unassigned_variable_op_assign")
	also_silenced += 1
