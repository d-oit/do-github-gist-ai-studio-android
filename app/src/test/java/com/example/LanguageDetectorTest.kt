package com.example

import com.example.data.repository.DetectionSource
import com.example.data.repository.LanguageDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LanguageDetectorTest {

  @Test
  fun testExtensionBasedDetection() {
    val ktResult = LanguageDetector.detectLanguageResult("MainActivity.kt")
    assertEquals("Kotlin", ktResult.language)
    assertEquals(DetectionSource.EXTENSION, ktResult.source)
    assertNull(ktResult.suggestedExtension)

    assertEquals("Java", LanguageDetector.detectLanguage("Service.java"))
    assertEquals("Python", LanguageDetector.detectLanguage("script.py"))
    assertEquals("JavaScript", LanguageDetector.detectLanguage("index.js"))
    assertEquals("TypeScript", LanguageDetector.detectLanguage("app.tsx"))
    assertEquals("JSON", LanguageDetector.detectLanguage("data.json"))
    assertEquals("XML", LanguageDetector.detectLanguage("layout.xml"))
    assertEquals("HTML", LanguageDetector.detectLanguage("page.html"))
    assertEquals("CSS", LanguageDetector.detectLanguage("style.scss"))
    assertEquals("Markdown", LanguageDetector.detectLanguage("readme.md"))
    assertEquals("YAML", LanguageDetector.detectLanguage("config.yml"))
    assertEquals("TOML", LanguageDetector.detectLanguage("settings.toml"))
    assertEquals("Rust", LanguageDetector.detectLanguage("lib.rs"))
    assertEquals("Go", LanguageDetector.detectLanguage("server.go"))
    assertEquals("Swift", LanguageDetector.detectLanguage("view.swift"))
    assertEquals("Ruby", LanguageDetector.detectLanguage("script.rb"))
    assertEquals("SQL", LanguageDetector.detectLanguage("schema.sql"))
    assertEquals("Shell", LanguageDetector.detectLanguage("deploy.sh"))
    assertEquals("Makefile", LanguageDetector.detectLanguage("Makefile"))
    assertEquals("Dockerfile", LanguageDetector.detectLanguage("Dockerfile"))
  }

  @Test
  fun testShebangContentHeuristics() {
    val pythonScript =
      """
      #!/usr/bin/env python3
      print("Hello from python script")
      """
        .trimIndent()
    val pyResult = LanguageDetector.detectLanguageResult("cli-tool", pythonScript)
    assertEquals("Python", pyResult.language)
    assertEquals(DetectionSource.CONTENT_HEURISTICS, pyResult.source)
    assertEquals(".py", pyResult.suggestedExtension)

    val bashScript =
      """
      #!/bin/bash
      set -e
      echo "Starting deployment..."
      """
        .trimIndent()
    val shResult = LanguageDetector.detectLanguageResult("deploy", bashScript)
    assertEquals("Shell", shResult.language)
    assertEquals(DetectionSource.CONTENT_HEURISTICS, shResult.source)
    assertEquals(".sh", shResult.suggestedExtension)

    val nodeScript =
      """
      #!/usr/bin/env node
      console.log(process.argv);
      """
        .trimIndent()
    val nodeResult = LanguageDetector.detectLanguageResult("run-node", nodeScript)
    assertEquals("JavaScript", nodeResult.language)
    assertEquals(".js", nodeResult.suggestedExtension)

    val rubyScript =
      """
      #!/usr/bin/env ruby
      puts "Ruby script"
      """
        .trimIndent()
    val rbResult = LanguageDetector.detectLanguageResult("generate", rubyScript)
    assertEquals("Ruby", rbResult.language)
    assertEquals(".rb", rbResult.suggestedExtension)
  }

  @Test
  fun testMarkupAndDataContentHeuristics() {
    val xml =
      """
      <?xml version="1.0" encoding="utf-8"?>
      <manifest package="com.example">
      </manifest>
      """
        .trimIndent()
    val xmlResult = LanguageDetector.detectLanguageResult("manifest", xml)
    assertEquals("XML", xmlResult.language)
    assertEquals(".xml", xmlResult.suggestedExtension)

    val html =
      """
      <!DOCTYPE html>
      <html>
        <head><title>Test</title></head>
        <body><div>Content</div></body>
      </html>
      """
        .trimIndent()
    val htmlResult = LanguageDetector.detectLanguageResult("page", html)
    assertEquals("HTML", htmlResult.language)
    assertEquals(".html", htmlResult.suggestedExtension)

    val json =
      """
      {
        "id": "12345",
        "name": "d.o.Gist Hub",
        "active": true
      }
      """
        .trimIndent()
    val jsonResult = LanguageDetector.detectLanguageResult("payload", json)
    assertEquals("JSON", jsonResult.language)
    assertEquals(".json", jsonResult.suggestedExtension)

    val toml =
      """
      [package]
      name = "my-crate"
      version = "0.1.0"
      """
        .trimIndent()
    val tomlResult = LanguageDetector.detectLanguageResult("Cargo", toml)
    assertEquals("TOML", tomlResult.language)
    assertEquals(".toml", tomlResult.suggestedExtension)

    val sql = "SELECT u.id, u.username FROM users u WHERE u.active = 1;"
    val sqlResult = LanguageDetector.detectLanguageResult("query", sql)
    assertEquals("SQL", sqlResult.language)
    assertEquals(".sql", sqlResult.suggestedExtension)

    val markdown =
      """
      # Project Documentation

      Here is a description of the project.
      - Item A
      - Item B
      """
        .trimIndent()
    val mdResult = LanguageDetector.detectLanguageResult("notes", markdown)
    assertEquals("Markdown", mdResult.language)
    assertEquals(".md", mdResult.suggestedExtension)
  }

  @Test
  fun testProgrammingLanguageCodeSignatures() {
    val kotlinCode =
      """
      package com.example

      data class User(val id: String, val name: String)

      fun greet(user: User): String {
          return "Hello, " + user.name
      }
      """
        .trimIndent()
    val ktResult = LanguageDetector.detectLanguageResult("snippet", kotlinCode)
    assertEquals("Kotlin", ktResult.language)
    assertEquals(".kt", ktResult.suggestedExtension)

    val javaCode =
      """
      public class Main {
          public static void main(String[] args) {
              System.out.println("Java execution");
          }
      }
      """
        .trimIndent()
    val javaResult = LanguageDetector.detectLanguageResult("snippet", javaCode)
    assertEquals("Java", javaResult.language)
    assertEquals(".java", javaResult.suggestedExtension)

    val pythonCode =
      """
      def calculate_fibonacci(n):
          if n <= 1:
              return n
          return calculate_fibonacci(n - 1) + calculate_fibonacci(n - 2)

      if __name__ == '__main__':
          print(calculate_fibonacci(10))
      """
        .trimIndent()
    val pyResult = LanguageDetector.detectLanguageResult("fib", pythonCode)
    assertEquals("Python", pyResult.language)
    assertEquals(".py", pyResult.suggestedExtension)

    val rustCode =
      """
      fn main() {
          let mut numbers = vec![1, 2, 3];
          println!("Items: {:?}", numbers);
      }
      """
        .trimIndent()
    val rustResult = LanguageDetector.detectLanguageResult("main_rs", rustCode)
    assertEquals("Rust", rustResult.language)
    assertEquals(".rs", rustResult.suggestedExtension)

    val goCode =
      """
      package main

      import (
          "fmt"
      )

      func main() {
          fmt.Println("Hello Go")
      }
      """
        .trimIndent()
    val goResult = LanguageDetector.detectLanguageResult("server", goCode)
    assertEquals("Go", goResult.language)
    assertEquals(".go", goResult.suggestedExtension)

    val tsCode =
      """
      interface GistItem {
          id: string;
          description: string;
          isPublic: boolean;
      }
      """
        .trimIndent()
    val tsResult = LanguageDetector.detectLanguageResult("types", tsCode)
    assertEquals("TypeScript", tsResult.language)
    assertEquals(".ts", tsResult.suggestedExtension)

    val jsCode =
      """
      function initApp() {
          console.log("App initialized");
          const config = { ready: true };
      }
      export default initApp;
      """
        .trimIndent()
    val jsResult = LanguageDetector.detectLanguageResult("util", jsCode)
    assertEquals("JavaScript", jsResult.language)
    assertEquals(".js", jsResult.suggestedExtension)
  }

  @Test
  fun testTxtFileHeuristicDetection() {
    val pythonInTxt =
      """
      def hello():
          print("Hello from text file")
      """
        .trimIndent()
    val result = LanguageDetector.detectLanguageResult("notes.txt", pythonInTxt)
    assertEquals("Python", result.language)
    assertEquals(DetectionSource.CONTENT_HEURISTICS, result.source)
    assertEquals(".py", result.suggestedExtension)
  }

  @Test
  fun testFilenameExtensionPriorityOverContent() {
    val kotlinContentInPythonFile = "fun main() { println(\"Kotlin\") }"
    val result = LanguageDetector.detectLanguageResult("script.py", kotlinContentInPythonFile)
    assertEquals("Python", result.language)
    assertEquals(DetectionSource.EXTENSION, result.source)
    assertNull(result.suggestedExtension)
  }

  @Test
  fun testApplySuggestedExtension() {
    assertEquals("snippet.kt", LanguageDetector.applySuggestedExtension("snippet", ".kt"))
    assertEquals("script.py", LanguageDetector.applySuggestedExtension("script.txt", ".py"))
    assertEquals("main.kt", LanguageDetector.applySuggestedExtension("main.kt", ".kt"))
    assertEquals("file.sh", LanguageDetector.applySuggestedExtension("", ".sh"))
    assertEquals("test.rs", LanguageDetector.applySuggestedExtension("test", "rs"))
  }
}
