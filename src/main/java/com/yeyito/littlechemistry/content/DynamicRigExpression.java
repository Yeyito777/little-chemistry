package com.yeyito.littlechemistry.content;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A small Molang-like arithmetic expression driving one animation axis. It is data, not code: numbers, named sources,
 * {@code + - * / %}, comparisons (1 or 0), {@code a ? b : c}, parentheses, and a fixed function set. Trigonometry takes
 * degrees, as in Bedrock Molang, so {@code sin(time*360)} completes one cycle per second.
 */
public final class DynamicRigExpression {
	public static final int MAX_LENGTH = 320;
	public static final int MAX_NODES = 96;
	private static final List<String> FUNCTIONS = List.of(
			"sin(deg)", "cos(deg)", "abs(x)", "min(a,b)", "max(a,b)", "clamp(x,lo,hi)", "lerp(a,b,t)", "sqrt(x)",
			"floor(x)", "ceil(x)", "round(x)", "sign(x)", "step(edge,x)", "smoothstep(lo,hi,x)", "pulse(period,duty,x)");

	private final String source;
	private final Node root;

	private DynamicRigExpression(String source, Node root) {
		this.source = source;
		this.root = root;
	}

	/** Parses and validates; {@code sources} resolves a name to its slot index or -1 when unknown. */
	public static DynamicRigExpression parse(String source, SourceResolver sources) {
		if (source == null || source.isBlank()) throw new IllegalArgumentException("Animation expression is empty");
		if (source.length() > MAX_LENGTH) {
			throw new IllegalArgumentException("Animation expression exceeds " + MAX_LENGTH + " characters: " + source);
		}
		Parser parser = new Parser(source, sources);
		Node root = parser.ternary();
		parser.skipSpace();
		if (parser.position < source.length()) throw parser.error("unexpected '" + source.charAt(parser.position) + "'");
		if (parser.nodes > MAX_NODES) {
			throw new IllegalArgumentException("Animation expression is too complex (" + parser.nodes + " terms, max "
					+ MAX_NODES + "): " + source);
		}
		return new DynamicRigExpression(source, root);
	}

	public String source() {
		return source;
	}

	/** Non-finite intermediate results collapse to 0 so one bad frame cannot poison a model pose. */
	public double evaluate(double[] values) {
		double result = root.evaluate(values);
		return Double.isFinite(result) ? result : 0.0;
	}

	/** True when the expression references no source, so the renderer may fold it into the rest pose. */
	public boolean isConstant() {
		return root instanceof Constant;
	}

	@FunctionalInterface
	public interface SourceResolver {
		int index(String name);
	}

	private interface Node {
		double evaluate(double[] values);
	}

	private record Constant(double value) implements Node {
		@Override public double evaluate(double[] values) { return value; }
	}

	private record Source(int index) implements Node {
		@Override public double evaluate(double[] values) { return values[index]; }
	}

	private record Unary(char operator, Node operand) implements Node {
		@Override public double evaluate(double[] values) {
			double value = operand.evaluate(values);
			return operator == '-' ? -value : value == 0.0 ? 1.0 : 0.0;
		}
	}

	private record Binary(String operator, Node left, Node right) implements Node {
		@Override public double evaluate(double[] values) {
			double a = left.evaluate(values);
			double b = right.evaluate(values);
			return switch (operator) {
				case "+" -> a + b;
				case "-" -> a - b;
				case "*" -> a * b;
				case "/" -> b == 0.0 ? 0.0 : a / b;
				case "%" -> b == 0.0 ? 0.0 : a - b * Math.floor(a / b);
				case "<" -> a < b ? 1 : 0;
				case "<=" -> a <= b ? 1 : 0;
				case ">" -> a > b ? 1 : 0;
				case ">=" -> a >= b ? 1 : 0;
				case "==" -> a == b ? 1 : 0;
				case "!=" -> a != b ? 1 : 0;
				case "&&" -> a != 0 && b != 0 ? 1 : 0;
				case "||" -> a != 0 || b != 0 ? 1 : 0;
				default -> throw new IllegalStateException(operator);
			};
		}
	}

	private record Conditional(Node condition, Node whenTrue, Node whenFalse) implements Node {
		@Override public double evaluate(double[] values) {
			return condition.evaluate(values) != 0.0 ? whenTrue.evaluate(values) : whenFalse.evaluate(values);
		}
	}

	private record Call(String name, Node[] arguments) implements Node {
		@Override public double evaluate(double[] values) {
			double a = arguments.length > 0 ? arguments[0].evaluate(values) : 0;
			double b = arguments.length > 1 ? arguments[1].evaluate(values) : 0;
			double c = arguments.length > 2 ? arguments[2].evaluate(values) : 0;
			return switch (name) {
				case "sin" -> Math.sin(Math.toRadians(a));
				case "cos" -> Math.cos(Math.toRadians(a));
				case "abs" -> Math.abs(a);
				case "min" -> Math.min(a, b);
				case "max" -> Math.max(a, b);
				case "clamp" -> Math.max(b, Math.min(c, a));
				case "lerp" -> a + (b - a) * c;
				case "sqrt" -> a <= 0 ? 0 : Math.sqrt(a);
				case "floor" -> Math.floor(a);
				case "ceil" -> Math.ceil(a);
				case "round" -> Math.round(a);
				case "sign" -> Math.signum(a);
				case "step" -> b >= a ? 1 : 0;
				case "smoothstep" -> {
					double t = b == a ? (c >= b ? 1 : 0) : Math.max(0, Math.min(1, (c - a) / (b - a)));
					yield t * t * (3 - 2 * t);
				}
				// 1 for the first duty fraction of each period of x, else 0: blinking lights, flickering flames.
				case "pulse" -> a <= 0 ? 0 : ((c / a) - Math.floor(c / a)) < b ? 1 : 0;
				default -> throw new IllegalStateException(name);
			};
		}

		static int arity(String name) {
			return switch (name) {
				case "sin", "cos", "abs", "sqrt", "floor", "ceil", "round", "sign" -> 1;
				case "min", "max", "step" -> 2;
				case "clamp", "lerp", "smoothstep", "pulse" -> 3;
				default -> -1;
			};
		}
	}

	private static final class Parser {
		private final String text;
		private final SourceResolver sources;
		private int position;
		private int nodes;

		Parser(String text, SourceResolver sources) {
			this.text = text;
			this.sources = sources;
		}

		Node ternary() {
			Node condition = or();
			skipSpace();
			if (!accept("?")) return condition;
			Node whenTrue = ternary();
			skipSpace();
			if (!accept(":")) throw error("expected ':' in a ? b : c");
			Node whenFalse = ternary();
			return count(new Conditional(condition, whenTrue, whenFalse));
		}

		Node or() {
			Node left = and();
			while (true) {
				skipSpace();
				if (accept("||")) left = binary("||", left, and());
				else return left;
			}
		}

		Node and() {
			Node left = comparison();
			while (true) {
				skipSpace();
				if (accept("&&")) left = binary("&&", left, comparison());
				else return left;
			}
		}

		Node comparison() {
			Node left = additive();
			while (true) {
				skipSpace();
				String operator = acceptAny("<=", ">=", "==", "!=", "<", ">");
				if (operator == null) return left;
				left = binary(operator, left, additive());
			}
		}

		Node additive() {
			Node left = multiplicative();
			while (true) {
				skipSpace();
				String operator = acceptAny("+", "-");
				if (operator == null) return left;
				left = binary(operator, left, multiplicative());
			}
		}

		Node multiplicative() {
			Node left = unary();
			while (true) {
				skipSpace();
				String operator = acceptAny("*", "/", "%");
				if (operator == null) return left;
				left = binary(operator, left, unary());
			}
		}

		Node unary() {
			skipSpace();
			if (accept("-")) {
				Node operand = unary();
				return operand instanceof Constant constant ? count(new Constant(-constant.value()))
						: count(new Unary('-', operand));
			}
			if (accept("+")) return unary();
			if (accept("!")) return count(new Unary('!', unary()));
			return primary();
		}

		Node primary() {
			skipSpace();
			if (position >= text.length()) throw error("unexpected end");
			char character = text.charAt(position);
			if (accept("(")) {
				Node inner = ternary();
				skipSpace();
				if (!accept(")")) throw error("missing ')'");
				return inner;
			}
			if (Character.isDigit(character) || character == '.') return number();
			if (Character.isLetter(character) || character == '_') {
				int start = position;
				while (position < text.length() && (Character.isLetterOrDigit(text.charAt(position))
						|| text.charAt(position) == '_' || text.charAt(position) == '.')) position++;
				String name = text.substring(start, position).toLowerCase(Locale.ROOT);
				skipSpace();
				if (accept("(")) return call(name, start);
				if (name.equals("pi")) return count(new Constant(Math.PI));
				int index = sources.index(name);
				if (index < 0) {
					position = start;
					throw error("unknown source '" + name + "'");
				}
				return count(new Source(index));
			}
			throw error("unexpected '" + character + "'");
		}

		private Node call(String name, int start) {
			int arity = Call.arity(name);
			if (arity < 0) {
				position = start;
				throw error("unknown function '" + name + "'; functions: " + String.join(", ", FUNCTIONS));
			}
			List<Node> arguments = new ArrayList<>();
			skipSpace();
			if (!accept(")")) {
				do {
					arguments.add(ternary());
					skipSpace();
				} while (accept(","));
				if (!accept(")")) throw error("missing ')' after arguments of " + name);
			}
			if (arguments.size() != arity) {
				position = start;
				throw error(name + " takes " + arity + " argument" + (arity == 1 ? "" : "s"));
			}
			Node[] values = arguments.toArray(Node[]::new);
			boolean constant = arguments.stream().allMatch(Constant.class::isInstance);
			Call call = new Call(name, values);
			return count(constant ? new Constant(call.evaluate(new double[0])) : call);
		}

		private Node number() {
			int start = position;
			while (position < text.length() && (Character.isDigit(text.charAt(position)) || text.charAt(position) == '.')) {
				position++;
			}
			if (position < text.length() && (text.charAt(position) == 'e' || text.charAt(position) == 'E')) {
				position++;
				if (position < text.length() && (text.charAt(position) == '-' || text.charAt(position) == '+')) position++;
				while (position < text.length() && Character.isDigit(text.charAt(position))) position++;
			}
			try {
				double value = Double.parseDouble(text.substring(start, position));
				if (!Double.isFinite(value)) throw new NumberFormatException();
				return count(new Constant(value));
			} catch (NumberFormatException invalid) {
				position = start;
				throw error("invalid number");
			}
		}

		private Node binary(String operator, Node left, Node right) {
			Binary binary = new Binary(operator, left, right);
			if (left instanceof Constant && right instanceof Constant) return count(new Constant(binary.evaluate(new double[0])));
			return count(binary);
		}

		private Node count(Node node) {
			nodes++;
			return node;
		}

		void skipSpace() {
			while (position < text.length() && Character.isWhitespace(text.charAt(position))) position++;
		}

		private boolean accept(String token) {
			if (!text.startsWith(token, position)) return false;
			// "<" must not swallow the first character of "<=", and "&"/"|" are only valid doubled.
			position += token.length();
			return true;
		}

		private String acceptAny(String... tokens) {
			for (String token : tokens) if (accept(token)) return token;
			return null;
		}

		IllegalArgumentException error(String message) {
			return new IllegalArgumentException("Animation expression \"" + text + "\": " + message + " at column "
					+ (position + 1));
		}
	}

	@Override
	public String toString() {
		return source;
	}
}
