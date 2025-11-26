package org.jid.duckdb.poc;

import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.function.Consumer;

/// Data extracted from [here](https://opencoesione.gov.it/en/opendata/#!progetti_tema_section)
/// Use this script to copy multiple times a parquet file so you can get to the 230M rows
/// ```java
/// for i in {1..100}
/// do
/// cp "./progetti_20250831.parquet" "./progetti_20250831_${i}.parquet"
/// done
/// ```
public class App {
    private static final String COUNT_QUERY = "SELECT count(*) FROM '../italianGovOriginalData230M/*.parquet'";

    private static final String COUNT_QUERY_WITH_FILTER = """
                  SELECT count(*) FROM '../italianGovOriginalData230M/*.parquet'
                  WHERE OC_DESCR_TIPO_AIUTO LIKE '%approvato%'
                """;

    private static final String GET_QUERY_WITH_FILTER = """
                  SELECT COD_LOCALE_PROGETTO, OC_TITOLO_PROGETTO, OC_DESCR_TIPO_AIUTO, OC_LINK
                  FROM '../italianGovOriginalData230M/*.parquet'
                  WHERE OC_DESCR_TIPO_AIUTO LIKE '%approvato%'
                """;

    public static void main() {

      var countQueryTime = runQuery(COUNT_QUERY, rs -> {
        try {
          rs.next();
          int count = rs.getInt(1);
          System.out.println("count: " + count);
        } catch (SQLException e) {
          throw new RuntimeException(e);
        }
      });
      System.out.println("countQueryTime in millis = " + countQueryTime.toMillis());


      var countQueryWithFilterTime = runQuery(COUNT_QUERY_WITH_FILTER, rs -> {
        try {
          rs.next();
          int count = rs.getInt(1);
          System.out.println("count with filter: " + count);
        } catch (SQLException e) {
          throw new RuntimeException(e);
        }
      });
      System.out.println("countQueryWithFilterTime in millis = " + countQueryWithFilterTime.toMillis());

      // Caching reduces allocation --> Performance increase
      Map<String, String> cache1 = HashMap.newHashMap(5_000_000);
      Map<String, String> cache2 = HashMap.newHashMap(5_000_000);
      Map<String, String> cache3 = HashMap.newHashMap(5_000_000);

      record Progetto(String locale, String titolo, String tipoAiuto, String link) {}
      var progetti = new ArrayList<Progetto>(5_000_000);

      var getQueryWithFilterTime = runQuery(GET_QUERY_WITH_FILTER, rs -> {
        try {
          while (rs.next()) {
          var localeProgetto = cache(cache1, rs.getString(1));
          var titoloProgetto = cache(cache2, rs.getString(2));
          var tipoAiuto = cache(cache3, rs.getString(3));
          var link = rs.getString(4);
          progetti.add(new Progetto(localeProgetto, titoloProgetto, tipoAiuto, link));
          }
        } catch (SQLException e) {
          throw new RuntimeException(e);
        }
      });
      System.out.println("progetti size = " + progetti.size());
      System.out.println("getQueryWithFilterTime in millis = " + getQueryWithFilterTime.toMillis());

    }

    private static String cache(Map<String, String> cache, String key) {
      return cache.computeIfAbsent(key, k -> k);
    }

    private static Duration runQuery(String query, Consumer<ResultSet> consumer) {
      Properties readOnlyProperty = new Properties();
//      readOnlyProperty.setProperty("duckdb.read_only", "true");
      try (
        var conn = DriverManager.getConnection("jdbc:duckdb:/tmp/my_database", readOnlyProperty);
        var stmt = conn.prepareStatement(query)
      ) {

        long init = System.nanoTime();
        ResultSet rs = stmt.executeQuery();
        consumer.accept(rs);
        long end = System.nanoTime();
        return Duration.ofNanos(end - init);
      } catch (SQLException e) {
        throw new RuntimeException(e);
      }
    }


}
