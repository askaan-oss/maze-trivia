package com.mazetrivia.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "questions")
public class Question {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "opt_a", nullable = false)
    private String optA;

    @Column(name = "opt_b", nullable = false)
    private String optB;

    @Column(name = "opt_c", nullable = false)
    private String optC;

    @Column(name = "opt_d", nullable = false)
    private String optD;

    @Column(name = "correct_opt", nullable = false, length = 1)
    private String correctOpt;

    @Column(nullable = false, length = 20)
    private String difficulty = "MEDIUM";

    public Question() {
    }

    public Question(Integer id, String content, String optA, String optB, String optC, String optD, String correctOpt, String difficulty) {
        this.id = id;
        this.content = content;
        this.optA = optA;
        this.optB = optB;
        this.optC = optC;
        this.optD = optD;
        this.correctOpt = correctOpt;
        this.difficulty = difficulty;
    }

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getOptA() {
        return optA;
    }

    public void setOptA(String optA) {
        this.optA = optA;
    }

    public String getOptB() {
        return optB;
    }

    public void setOptB(String optB) {
        this.optB = optB;
    }

    public String getOptC() {
        return optC;
    }

    public void setOptC(String optC) {
        this.optC = optC;
    }

    public String getOptD() {
        return optD;
    }

    public void setOptD(String optD) {
        this.optD = optD;
    }

    public String getCorrectOpt() {
        return correctOpt;
    }

    public void setCorrectOpt(String correctOpt) {
        this.correctOpt = correctOpt;
    }

    public String getDifficulty() {
        return difficulty;
    }

    public void setDifficulty(String difficulty) {
        this.difficulty = difficulty;
    }
}
