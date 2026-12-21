func f(a, b, items):
	if a.x == a.x:  # Noncompliant
		return a - a  # Noncompliant
	if a and a or b != b:  # Noncompliant 2
		return (a + b) % (a + b)  # Noncompliant
	if items[0] not in items[0]:  # Noncompliant
		return a.x == b.x
	if a - b == a - b:  # Noncompliant
		return a + a * a ** a << a >> a
	if randi() == randi() or a - b - b == -a:
		return a == a.a
	if 1 == 1 and true or -1 - -1:
		return $A == $A  # Noncompliant
	return a.b == b
