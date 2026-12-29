package net.mehvahdjukaar.polytone.common.exp;

import net.objecthunter.exp4j.Expression;
import net.objecthunter.exp4j.ExpressionBuilder;

import java.util.HashSet;

public class ConcurrentExpression implements IExpression {

    private final ThreadLocal<IExpression> copies;

    public ConcurrentExpression(Expression existing) {
        copies = ThreadLocal.withInitial(() -> new ExpressionDelegate(new Expression(existing)));
    }

    public static ConcurrentExpression of(ExpressionBuilder operator) {
        return new ConcurrentExpression(operator.build());
    }

    @Override
    public IVars varBuilder() {
        return copies.get().varBuilder();
    }

    @Override
    public double evaluate(IVars vars) {
        return copies.get().evaluate(vars);
    }
}
