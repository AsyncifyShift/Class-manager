package com.example.data

object StarterData {
    const val STANDARD_ID = "std_science_12th"
    const val STANDARD_NAME = "Science 12th"

    val SUBJECTS = listOf(
        Triple("sub_physics", "Physics", 100),
        Triple("sub_chemistry", "Chemistry", 100),
        Triple("sub_maths", "Maths", 100),
        Triple("sub_biology", "Biology", 100),
        Triple("sub_cs", "Computer Science", 100),
        Triple("sub_economics", "Economics", 100),
        Triple("sub_psychology", "Psychology", 100),
        Triple("sub_geography", "Geography", 100),
    )

    val STUDENTS = listOf(
        "Aarav Patel",
        "Ananya Sharma",
        "Arjun Mehta",
        "Diya Nair",
        "Ishaan Verma",
        "Kavya Iyer",
        "Krishna Desai",
        "Meera Joshi",
        "Neel Kulkarni",
        "Nitya Rao",
        "Omkar Sawant",
        "Pooja Shah",
        "Pranav Gupta",
        "Riya Malhotra",
        "Rohan Menon",
        "Saanvi Kapoor",
        "Siddharth Jain",
        "Sneha Reddy",
        "Tanvi Bhat",
        "Varun Choudhary",
        "Aisha Khan",
        "Devansh Tiwari",
        "Esha Sengupta",
        "Harshil Vyas",
        "Jiya Agarwal",
        "Karan Banerjee",
        "Lakshmi Menon",
        "Manav Trivedi",
        "Neha Kulkarni",
        "Yashwant More",
    )

    fun buildStarterSubjects(userId: String): List<SubjectItem> =
        SUBJECTS.mapIndexed { index, (id, name, max) ->
            SubjectItem(
                id = id,
                standardId = STANDARD_ID,
                name = name,
                maxMarks = max,
                sortOrder = index,
            )
        }

    fun buildStarterStudents(): List<StudentItem> =
        STUDENTS.mapIndexed { index, name ->
            // Realistic elective groups across Physics/Chemistry + Maths/Bio/CS/Economics/Psychology/Geography
            val subjects = mutableListOf("sub_physics", "sub_chemistry")
            when (index % 4) {
                0 -> subjects.addAll(listOf("sub_maths", "sub_cs"))
                1 -> subjects.addAll(listOf("sub_biology", "sub_psychology"))
                2 -> subjects.addAll(listOf("sub_maths", "sub_economics"))
                else -> subjects.addAll(listOf("sub_biology", "sub_geography"))
            }
            StudentItem(
                id = "stu_sci_${(index + 1).toString().padStart(2, '0')}",
                standardId = STANDARD_ID,
                name = name,
                subjectIds = subjects,
                rollOrder = index + 1,
            )
        }

    fun buildStarterAttendance(students: List<StudentItem>): AttendanceSheetItem {
        val records = buildMap {
            students.forEachIndexed { i, student ->
                when {
                    i % 7 == 0 -> put(student.id, "A")
                    else -> put(student.id, "P")
                }
            }
        }
        return AttendanceSheetItem(
            id = "att_starter_today",
            standardId = STANDARD_ID,
            title = "Weekly Test Attendance",
            subjectName = "",
            date = todayIsoDate(),
            records = records,
            updatedAtMillis = System.currentTimeMillis(),
        )
    }

    fun buildStarterTest(
        students: List<StudentItem>,
        subjects: List<SubjectItem>,
    ): TestRecordItem {
        val maxMap = subjects.associate { it.id to it.maxMarks }
        val marksMap = mutableMapOf<String, String>()
        val sampleScores = listOf("92", "84", "76", "68", "59", "71", "44", "A", "88", "63", "95", "E", "79", "52", "81")
        students.forEachIndexed { sIdx, student ->
            student.subjectIds.forEachIndexed { subIdx, subId ->
                val value = sampleScores[(sIdx * 3 + subIdx * 2) % sampleScores.size]
                marksMap[TestRecordItem.markKey(subId, student.id)] = value
            }
        }
        return TestRecordItem(
            id = "test_unit_1",
            standardId = STANDARD_ID,
            className = STANDARD_NAME,
            testName = "Unit Test 1",
            date = todayIsoDate(),
            subjectMaxMarks = maxMap,
            marks = marksMap,
            updatedAtMillis = System.currentTimeMillis(),
        )
    }
}
