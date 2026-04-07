package com.example;

/**
 * Simple calculator for demonstration purposes
 */
public class Calculator {
    
    /**
     * Add two numbers
     */
    public int add(int a, int b) {
        return a + b;
    }
    
    /**
     * Subtract two numbers
     */
    public int subtract(int a, int b) {
        return a - b;
    }
    
    /**
     * Multiply two numbers
     */
    public int multiply(int a, int b) {
        return a * b;
    }
    
    /**
     * Divide two numbers
     * @throws IllegalArgumentException if divisor is zero
     */
    public int divide(int a, int b) {
        if (b == 0) {
            throw new IllegalArgumentException("Cannot divide by zero");
        }
        return a / b;
    }
    
    /**
     * Calculate percentage
     */
    public double percentage(double value, double percent) {
        return (value * percent) / 100.0;
    }
    
    /**
     * Check if number is even
     */
    public boolean isEven(int number) {
        return number % 2 == 0;
    }
}
