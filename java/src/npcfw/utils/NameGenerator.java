package npcfw.utils;

import java.util.Random;

public class NameGenerator {
   private static final String[] MALE_NAMES = new String[]{
      "James",
      "John",
      "Robert",
      "Michael",
      "William",
      "David",
      "Richard",
      "Joseph",
      "Thomas",
      "Charles",
      "Christopher",
      "Daniel",
      "Matthew",
      "Anthony",
      "Mark",
      "Donald",
      "Steven",
      "Paul",
      "Andrew",
      "Joshua",
      "Kenneth",
      "Kevin",
      "Brian",
      "George",
      "Edward",
      "Ronald",
      "Timothy",
      "Jason",
      "Jeffrey",
      "Ryan"
   };
   private static final String[] FEMALE_NAMES = new String[]{
      "Mary",
      "Patricia",
      "Jennifer",
      "Linda",
      "Elizabeth",
      "Barbara",
      "Susan",
      "Jessica",
      "Sarah",
      "Karen",
      "Nancy",
      "Lisa",
      "Betty",
      "Margaret",
      "Sandra",
      "Ashley",
      "Dorothy",
      "Kimberly",
      "Emily",
      "Donna",
      "Michelle",
      "Carol",
      "Amanda",
      "Melissa",
      "Deborah",
      "Stephanie",
      "Rebecca",
      "Laura",
      "Sharon",
      "Cynthia"
   };
   private static final String[] SURNAMES = new String[]{
      "Smith",
      "Johnson",
      "Williams",
      "Brown",
      "Jones",
      "Garcia",
      "Miller",
      "Davis",
      "Rodriguez",
      "Martinez",
      "Hernandez",
      "Lopez",
      "Gonzalez",
      "Wilson",
      "Anderson",
      "Thomas",
      "Taylor",
      "Moore",
      "Jackson",
      "Martin",
      "Lee",
      "Perez",
      "Thompson",
      "White",
      "Harris",
      "Sanchez",
      "Clark",
      "Ramirez",
      "Lewis",
      "Robinson"
   };
   private static final Random random = new Random();

   public static String generate(boolean var0) {
      String var1 = var0 ? FEMALE_NAMES[random.nextInt(FEMALE_NAMES.length)] : MALE_NAMES[random.nextInt(MALE_NAMES.length)];
      String var2 = SURNAMES[random.nextInt(SURNAMES.length)];
      return var1 + " " + var2;
   }
}
