extends Node2D
var health := 1
var speed := 1:
	set(value):
		speed = value
func f(amount, other):
	var local = 1
	local = local  # Noncompliant
	amount = amount  # Noncompliant
	self.health = health  # Noncompliant
	health = self.health; health = amount  # Noncompliant
	speed = speed
	position = position
	other.health = other.health
	other[0] = other[0]
	local = local + 1
	local += local
	local = amount
func g(health):
	self.health = health
