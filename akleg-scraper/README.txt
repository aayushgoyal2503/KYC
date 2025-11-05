===========================================
AK Legislature Web Scraper (Java Assignment)

Submitted by: Aayush Goyal  
Submission Date: 4th November  
Time Taken: ~3.5 hours (setup, coding, testing, and cleanup)

-------------------------------------------
Project Description
-------------------------------------------
This Java program scrapes data from the Alaska State Legislature Senate page:
URL: https://akleg.gov/senate.php

It extracts the following fields for each senator:
  - Name
  - Title
  - Position (District)
  - Party
  - Address
  - Phone
  - Email
  - URL (profile page)

The data is stored in a formatted JSON file named `output.json`.

-------------------------------------------
Technologies Used
-------------------------------------------
- Java 21
- Selenium WebDriver
- Jsoup (for HTML parsing)
- Gson (for JSON output)
- Maven (for dependency management)

-------------------------------------------
How to Run
-------------------------------------------
1. Make sure you have **Java 21** and **Maven** installed.
2. Navigate to the project directory:
   cd akleg-scraper
3. Run the scraper:
   mvn compile exec:java -Dexec.mainClass="scraper.Main"
4. The output will be saved in:
   output.json

-------------------------------------------
Project Structure
-------------------------------------------
akleg-scraper/
├── pom.xml
├── .gitignore
├── README.txt
├── output.json
└── src/
    └── main/
        └── java/
            └── scraper/
                ├── Main.java
                └── Senator.java

-------------------------------------------
Notes
-------------------------------------------
- The scraper uses Selenium’s headless mode to navigate senator profiles.
- Jsoup is used to clean and extract contact details.
- output.json contains a clean array of all 20 senators.
- The code is well-commented for clarity.
