package com.example.hik_chitato

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.hik_chitato.data.repository.AuthRepository
import com.example.hik_chitato.databinding.FragmentProfileBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/* Pertemuan 14: Fitur Camera Capture Foto Profil */
class ProfileFragment : Fragment() {

    private var _binding: FragmentProfileBinding? = null
    private val binding get() = _binding!!
    private val authRepository = AuthRepository()

    private var tempPhotoUri: Uri? = null

    // Pertemuan 14: Launcher Izin Kamera
    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            openCamera()
        } else {
            Toast.makeText(requireContext(), "Izin kamera ditolak. Tidak dapat mengambil foto profil.", Toast.LENGTH_SHORT).show()
        }
    }

    // Pertemuan 14: Launcher TakePicture dengan URI FileProvider
    private val takePictureLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        if (success) {
            val currentUserId = authRepository.getCurrentUserId()
            if (currentUserId != null) {
                val tempFile = File(requireContext().cacheDir, "temp_profile_photo.jpg")
                if (tempFile.exists()) {
                    val photosDir = File(requireContext().filesDir, "photos")
                    if (!photosDir.exists()) photosDir.mkdirs()
                    val destFile = File(photosDir, "profile_${currentUserId}.jpg")
                    tempFile.copyTo(destFile, overwrite = true)
                    tempFile.delete()

                    val sharedPref = requireContext().getSharedPreferences("user_pref", Context.MODE_PRIVATE)
                    sharedPref.edit().putString("profile_photo_${currentUserId}", destFile.absolutePath).apply()

                    loadProfilePhoto(currentUserId)
                    Toast.makeText(requireContext(), "Foto profil berhasil diperbarui!", Toast.LENGTH_SHORT).show()
                }
            }
        } else {
            // Hapus file temporary jika batal agar foto lama tidak rusak
            val tempFile = File(requireContext().cacheDir, "temp_profile_photo.jpg")
            if (tempFile.exists()) tempFile.delete()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Set Profil Developer
        binding.tvProfileName.text = getString(R.string.dev_name)
        binding.tvProfileNim.text = getString(R.string.dev_nim)

        // Pertemuan 14: Muat foto profil jika user sudah login
        val currentUserId = authRepository.getCurrentUserId()
        if (currentUserId != null) {
            loadProfilePhoto(currentUserId)
        }

        // Pertemuan 14: Listener Tombol Ambil Foto
        binding.btnTakePhoto.setOnClickListener {
            checkPermissionAndTakePhoto()
        }

        // Fitur Rating & Ulasan Layanan Salon
        setupRatingAndReview()

        // Logout Feature (Supabase Auth signOut)
        binding.btnLogout.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Konfirmasi Logout")
                .setMessage("Apakah Anda yakin ingin keluar dari akun Salon Oscardo dan kembali ke Halaman Login?")
                .setPositiveButton("Ya") { _, _ ->
                    lifecycleScope.launch(Dispatchers.IO) {
                        authRepository.signOut()

                        withContext(Dispatchers.Main) {
                            val sharedPref = requireContext().getSharedPreferences("user_pref", Context.MODE_PRIVATE)
                            sharedPref.edit().remove("isLogin").remove("username").apply()

                            Toast.makeText(requireContext(), "Berhasil Logout dari Salon Oscardo", Toast.LENGTH_SHORT).show()

                            val intent = Intent(requireContext(), AuthActivity::class.java)
                            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                            startActivity(intent)
                            requireActivity().finish()
                        }
                    }
                }
                .setNegativeButton("Batal") { dialog, _ ->
                    dialog.dismiss()
                }
                .show()
        }
    }

    // Pertemuan 14: Periksa Izin dan Buka Kamera
    private fun checkPermissionAndTakePhoto() {
        val currentUserId = authRepository.getCurrentUserId()
        if (currentUserId == null) {
            Toast.makeText(requireContext(), "Silahkan login terlebih dahulu!", Toast.LENGTH_SHORT).show()
            return
        }

        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            openCamera()
        } else {
            requestPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Pertemuan 14: Buka Kamera via FileProvider
    private fun openCamera() {
        try {
            val tempFile = File(requireContext().cacheDir, "temp_profile_photo.jpg")
            if (tempFile.exists()) tempFile.delete()
            tempFile.createNewFile()

            val authority = "${requireContext().packageName}.fileprovider"
            val uri = FileProvider.getUriForFile(requireContext(), authority, tempFile)
            tempPhotoUri = uri
            takePictureLauncher.launch(uri)
        } catch (e: Exception) {
            Toast.makeText(requireContext(), "Gagal membuka kamera: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
        }
    }

    // Pertemuan 14: Muat Foto Profil dari SharedPreferences / File internal
    private fun loadProfilePhoto(userId: String) {
        val sharedPref = requireContext().getSharedPreferences("user_pref", Context.MODE_PRIVATE)
        val photoPath = sharedPref.getString("profile_photo_${userId}", null)

        if (!photoPath.isNullOrEmpty() && File(photoPath).exists()) {
            val bitmap = decodeAndRotateImage(photoPath, 300)
            if (bitmap != null) {
                binding.imgProfilePhoto.setPadding(0, 0, 0, 0)
                binding.imgProfilePhoto.imageTintList = null
                binding.imgProfilePhoto.scaleType = ImageView.ScaleType.CENTER_CROP
                binding.imgProfilePhoto.setImageBitmap(bitmap)
                return
            }
        }

        // Tampilkan ikon default jika belum ada foto profil
        val pad = (16 * resources.displayMetrics.density).toInt()
        binding.imgProfilePhoto.setPadding(pad, pad, pad, pad)
        binding.imgProfilePhoto.imageTintList = ColorStateList.valueOf(
            ContextCompat.getColor(requireContext(), R.color.oscardo_gold_bright)
        )
        binding.imgProfilePhoto.scaleType = ImageView.ScaleType.FIT_CENTER
        binding.imgProfilePhoto.setImageResource(R.drawable.ic_profile)
    }

    // Pertemuan 14: Decode foto ukuran diperkecil (downsample) dan rotasi EXIF
    private fun decodeAndRotateImage(filePath: String, targetSize: Int): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(filePath, options)

        var sampleSize = 1
        val (width, height) = options.outWidth to options.outHeight
        if (width > targetSize || height > targetSize) {
            val halfWidth = width / 2
            val halfHeight = height / 2
            while (halfWidth / sampleSize >= targetSize && halfHeight / sampleSize >= targetSize) {
                sampleSize *= 2
            }
        }

        val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decodedBitmap = BitmapFactory.decodeFile(filePath, decodeOptions) ?: return null

        return try {
            val exifInterface = ExifInterface(filePath)
            val orientation = exifInterface.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_UNDEFINED
            )
            val rotationAngle = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (rotationAngle != 0f) {
                val matrix = Matrix().apply { postRotate(rotationAngle) }
                Bitmap.createBitmap(decodedBitmap, 0, 0, decodedBitmap.width, decodedBitmap.height, matrix, true)
            } else {
                decodedBitmap
            }
        } catch (e: Exception) {
            decodedBitmap
        }
    }

    private fun setupRatingAndReview() {
        val reviewPref = requireContext().getSharedPreferences("review_pref", Context.MODE_PRIVATE)

        val savedRating = reviewPref.getFloat("saved_rating", 0f)
        val savedReview = reviewPref.getString("saved_review", "") ?: ""

        if (savedRating > 0f) {
            binding.ratingBarSalon.rating = savedRating
            binding.edtRatingReview.setText(savedReview)
            displaySavedReview(savedRating, savedReview)
        }

        binding.btnSubmitRating.setOnClickListener {
            val rating = binding.ratingBarSalon.rating
            val reviewText = binding.edtRatingReview.text.toString().trim()

            if (rating <= 0f) {
                Toast.makeText(requireContext(), "Silahkan berikan rating bintang (1-5) terlebih dahulu!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            reviewPref.edit().apply {
                putFloat("saved_rating", rating)
                putString("saved_review", reviewText)
                apply()
            }

            displaySavedReview(rating, reviewText)
            Toast.makeText(requireContext(), "Terima kasih! Rating & Ulasan Anda berhasil disimpan.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun displaySavedReview(rating: Float, review: String) {
        binding.layoutSavedReview.visibility = View.VISIBLE
        binding.tvSavedRatingScore.text = "Rating Anda: ⭐ $rating / 5.0"
        binding.tvSavedReviewText.text = if (review.isNotEmpty()) "Ulasan: \"$review\"" else "Ulasan: (Tanpa teks ulasan)"
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
