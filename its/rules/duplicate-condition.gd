func f(a, b):
	if a == 1:
		pass
	elif b:
		pass
	elif a == 1:  # Noncompliant
		pass
	elif a == 2:
		pass
	elif (b):
		pass
	else:
		if b:
			pass
	if a == 1:
		pass
	if a == 1:
		pass
	if randf() < 0.5:
		pass
	elif randf() < 0.5:
		pass
