package dev.factions.war.ai;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.Random;

/**
 * Tiny dense neural network (spec 31.1 permits any suitable decision system;
 * the user requested a simple learned one): input -> tanh hidden layer ->
 * linear output. Trained online with plain stochastic gradient descent and
 * serializes its weights to NBT so a faction's brain survives restarts.
 * Pure math, unit-tested without any Minecraft world.
 */
public final class NeuralNet {

    private final int inputSize;
    private final int hiddenSize;
    private final int outputSize;
    private final float[][] w1;
    private final float[] b1;
    private final float[][] w2;
    private final float[] b2;

    /** Hidden activations of the last {@link #forward} call (for training). */
    private float[] lastHidden = new float[0];
    private float[] lastOutput = new float[0];
    private float[] lastInput = new float[0];

    public NeuralNet(int inputSize, int hiddenSize, int outputSize, Random random) {
        if (inputSize <= 0 || hiddenSize <= 0 || outputSize <= 0) {
            throw new IllegalArgumentException("network layers must be positive");
        }
        this.inputSize = inputSize;
        this.hiddenSize = hiddenSize;
        this.outputSize = outputSize;
        this.w1 = new float[hiddenSize][inputSize];
        this.b1 = new float[hiddenSize];
        this.w2 = new float[outputSize][hiddenSize];
        this.b2 = new float[outputSize];
        for (int j = 0; j < hiddenSize; j++) {
            for (int i = 0; i < inputSize; i++) {
                w1[j][i] = (random.nextFloat() * 2f - 1f) / inputSize;
            }
        }
        for (int k = 0; k < outputSize; k++) {
            for (int j = 0; j < hiddenSize; j++) {
                w2[k][j] = (random.nextFloat() * 2f - 1f) / hiddenSize;
            }
        }
    }

    private NeuralNet(int inputSize, int hiddenSize, int outputSize,
                      float[][] w1, float[] b1, float[][] w2, float[] b2) {
        this.inputSize = inputSize;
        this.hiddenSize = hiddenSize;
        this.outputSize = outputSize;
        this.w1 = w1;
        this.b1 = b1;
        this.w2 = w2;
        this.b2 = b2;
    }

    public int inputSize() {
        return inputSize;
    }

    public int hiddenSize() {
        return hiddenSize;
    }

    public int outputSize() {
        return outputSize;
    }

    /** Runs the network; output size equals {@code outputSize}. */
    public float[] forward(float[] input) {
        if (input == null || input.length != inputSize) {
            throw new IllegalArgumentException("expected input of size " + inputSize);
        }
        float[] hidden = new float[hiddenSize];
        for (int j = 0; j < hiddenSize; j++) {
            float sum = b1[j];
            for (int i = 0; i < inputSize; i++) {
                sum += w1[j][i] * input[i];
            }
            hidden[j] = (float) Math.tanh(sum);
        }
        lastHidden = hidden;
        lastInput = input.clone();
        float[] out = new float[outputSize];
        for (int k = 0; k < outputSize; k++) {
            float sum = b2[k];
            for (int j = 0; j < hiddenSize; j++) {
                sum += w2[k][j] * hidden[j];
            }
            out[k] = sum;
        }
        lastOutput = out;
        return out;
    }

    /**
     * One SGD step toward {@code target} using the activations of the most
     * recent forward pass, so callers decide-then-learn.
     */
    public void train(float[] target, float learningRate) {
        if (target == null || target.length != outputSize) {
            throw new IllegalArgumentException("expected target of size " + outputSize);
        }
        if (lastHidden.length != hiddenSize || lastOutput.length != outputSize
                || lastInput.length != inputSize) {
            return;
        }
        float[] deltaHidden = new float[hiddenSize];
        for (int k = 0; k < outputSize; k++) {
            float deltaOut = target[k] - lastOutput[k];
            for (int j = 0; j < hiddenSize; j++) {
                deltaHidden[j] += w2[k][j] * deltaOut;
                w2[k][j] += learningRate * deltaOut * lastHidden[j];
            }
            b2[k] += learningRate * deltaOut;
        }
        for (int j = 0; j < hiddenSize; j++) {
            float dh = deltaHidden[j] * (1f - lastHidden[j] * lastHidden[j]);
            for (int i = 0; i < inputSize; i++) {
                w1[j][i] += learningRate * dh * lastInput[i];
            }
            b1[j] += learningRate * dh;
        }
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("in", inputSize);
        tag.putInt("hid", hiddenSize);
        tag.putInt("out", outputSize);
        tag.put("w1", saveMatrix(w1));
        tag.put("b1", saveVector(b1));
        tag.put("w2", saveMatrix(w2));
        tag.put("b2", saveVector(b2));
        return tag;
    }

    @javax.annotation.Nullable
    public static NeuralNet load(@javax.annotation.Nullable CompoundTag tag) {
        if (tag == null || !tag.contains("in") || !tag.contains("w1") || !tag.contains("w2")) {
            return null;
        }
        int in = tag.getInt("in");
        int hid = tag.getInt("hid");
        int out = tag.getInt("out");
        float[][] w1 = loadMatrix(tag.getList("w1", Tag.TAG_LIST), hid, in);
        float[] b1 = loadVector(tag.getList("b1", Tag.TAG_FLOAT), hid);
        float[][] w2 = loadMatrix(tag.getList("w2", Tag.TAG_LIST), out, hid);
        float[] b2 = loadVector(tag.getList("b2", Tag.TAG_FLOAT), out);
        if (w1 == null || b1 == null || w2 == null || b2 == null) {
            return null;
        }
        return new NeuralNet(in, hid, out, w1, b1, w2, b2);
    }

    private static ListTag saveMatrix(float[][] m) {
        ListTag rows = new ListTag();
        for (float[] row : m) {
            rows.add(saveVector(row));
        }
        return rows;
    }

    private static ListTag saveVector(float[] v) {
        ListTag list = new ListTag();
        for (float f : v) {
            list.add(FloatTag.valueOf(f));
        }
        return list;
    }

    @javax.annotation.Nullable
    private static float[][] loadMatrix(ListTag rows, int expectedRows, int expectedCols) {
        if (rows.size() != expectedRows) {
            return null;
        }
        float[][] m = new float[expectedRows][];
        for (int r = 0; r < expectedRows; r++) {
            float[] v = loadVector(rows.getList(r), expectedCols);
            if (v == null) {
                return null;
            }
            m[r] = v;
        }
        return m;
    }

    @javax.annotation.Nullable
    private static float[] loadVector(ListTag list, int expectedSize) {
        if (list.size() != expectedSize) {
            return null;
        }
        float[] v = new float[expectedSize];
        for (int i = 0; i < expectedSize; i++) {
            v[i] = list.getFloat(i);
        }
        return v;
    }
}
